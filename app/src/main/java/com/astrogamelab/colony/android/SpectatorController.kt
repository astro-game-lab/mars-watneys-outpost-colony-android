package com.astrogamelab.colony.android

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astrogamelab.colony.network.*
import com.astrogamelab.colony.protocol.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.IOException
import kotlin.random.Random

sealed interface Screen {
    data object Loading : Screen
    data class Authorize(val challenge: DeviceChallenge?, val remaining: Int = 0, val message: String? = null) : Screen
    data class Home(val state: HomeState, val message: String? = null, val busy: Boolean = false): Screen
    data class Watching(val id: String, val name: String, val frame: FrameState? = null, val events: List<PublicEvent> = emptyList(), val message: String? = null): Screen
    data class Error(val message: String) : Screen
}

/** UI jobs exist only while foregrounded. Only service-issued IDs can be admitted. */
class SpectatorController(private val service: SpectatorService, private val session: SessionManager): ViewModel() {
    private val mutable = MutableStateFlow<Screen>(Screen.Loading)
    val screen = mutable.asStateFlow()
    private var loop: Job? = null
    private var command: Job? = null
    private var foreground = false
    private var match: String? = null
    private var reducer: PublicFrameReducer? = null
    private var challenge: DeviceChallenge? = null
    private var challengeEnd = 0L
    private fun replace(block: suspend CoroutineScope.() -> Unit) {
        loop?.cancel()
        loop = viewModelScope.launch(block=block)
    }
    fun resume() {
        if(foreground)return
        foreground=true
        restart()
    }
    fun pause() { foreground=false; loop?.cancel(); command?.cancel() }
    fun restart() {
        if(!foreground)return
        replace {
            val resumeMatch=match
            try {
                val g=session.current()
                if(resumeMatch==null)homeLoop(g.name) else watchLoop(resumeMatch,g.name)
            } catch(_:AuthorizationExpired) { pairLoop() }
              catch(e:CancellationException){throw e}
              catch(_:Exception){ mutable.value=Screen.Error("Connection unavailable. Please retry.") }
        }
    }
    private suspend fun pairLoop() {
        match=null; reducer=null
        while(currentCoroutineContext().isActive){
            try {
                val now=System.currentTimeMillis()
                val c=challenge?.takeIf{challengeEnd>now}?:session.start().also {
                    challenge=it; challengeEnd=System.currentTimeMillis()+it.expiresIn*1000L
                }
                var interval=c.interval.coerceAtLeast(5)
                while(System.currentTimeMillis()<challengeEnd) {
                    mutable.value=Screen.Authorize(c, ((challengeEnd-System.currentTimeMillis())/1000).toInt().coerceAtLeast(0))
                    delay(interval*1000L)
                    when(val status=session.claim(c)){
                        is PairStatus.Pending -> interval=status.interval.coerceAtLeast(5)
                        is PairStatus.Authorized -> {challenge=null; homeLoop(status.grant.name);return}
                    }
                }
                challenge=null
            }catch(e:CancellationException){throw e}
             catch(e:ApiFailure){
                 if(e.status in setOf(400,404,410)){challenge=null}
                 mutable.value=Screen.Authorize(challenge,((challengeEnd-System.currentTimeMillis())/1000).toInt().coerceAtLeast(0),"Waiting for authorization. Retrying…")
                 delay((e.retrySeconds?:5)*1000L)
             }catch(_:Exception){
                 mutable.value=Screen.Authorize(challenge,((challengeEnd-System.currentTimeMillis())/1000).toInt().coerceAtLeast(0),"Connection unavailable. Retrying…")
                 delay(5000)
             }
        }
    }
    private suspend fun <T> authorized(action:suspend (NativeGrant)->T):T {
        val g=session.current()
        return try { action(g) }catch(e:ApiFailure){if(e.status==401) action(session.current(true)) else throw e}
    }
    private suspend fun homeLoop(name:String) {
        mutable.value=(mutable.value as? Screen.Home)?:Screen.Home(HomeState(name))
        while(currentCoroutineContext().isActive){
            try{
                val h=authorized{service.home(it.access)}
                require(h.name==name)
                if(command?.isActive!=true) mutable.value=Screen.Home(h)
            }catch(_:AuthorizationExpired){pairLoop();return}
             catch(e:CancellationException){throw e}
             catch(e:Exception){
                val last=(mutable.value as? Screen.Home)?.state?:HomeState(name)
                mutable.value=Screen.Home(last,"Unable to refresh games. Retrying…")
             }
            delay(6000)
        }
    }
    fun watch(id:String) {
        val h=mutable.value as? Screen.Home?:return
        if(h.busy || (h.state.watchable+h.state.watchInvites).none{it.id==id})return
        match=id; reducer=PublicFrameReducer(id)
        replace { watchLoop(id,h.state.name) }
    }
    fun reject(id:String) {
        val h=mutable.value as? Screen.Home?:return
        if(h.busy||h.state.watchInvites.none{it.id==id})return
        mutable.value=h.copy(busy=true)
        command=viewModelScope.launch{
            try{
                authorized{service.reject(id,it.access)}
                mutable.value=Screen.Home(authorized{service.home(it.access)})
            }catch(_:AuthorizationExpired){restart()}
             catch(e:CancellationException){throw e}
             catch(_:Exception){mutable.value=h.copy(message="Could not reject invitation. Try again.")}
        }
    }
    private suspend fun watchLoop(id:String,name:String) {
        var parser=reducer?:PublicFrameReducer(id).also{reducer=it}
        var backoff=1
        var full=false
        mutable.value=Screen.Watching(id,name,parser.state.takeIf{it.publicSnapshot!=null},message="Connecting…")
        while(currentCoroutineContext().isActive && match==id){
            var connection:WatchConnection?=null
            try{
                val admission=authorized{service.admit(id,it.access)}
                require(admission.name==name)
                val grant=session.current()
                if(full) { parser=PublicFrameReducer(id); reducer=parser; full=false }
                connection=service.stream(id,parser.state.seq.coerceAtLeast(0),admission.ticket,grant.access)
                withTimeout((grant.expiresAt-System.currentTimeMillis()).coerceAtLeast(1000L)){
                    for(msg in connection.messages){
                        when(msg){
                            SocketEvent.Open -> Unit
                            is SocketEvent.Text -> when(val result=parser.accept(msg.data)){
                                is FrameResult.Welcome -> require(result.name==name)
                                is FrameResult.Applied -> {
                                    backoff=1
                                    mutable.value=Screen.Watching(id,name,result.state,result.notices,null)
                                    if(result.state.ended=="finished")return@withTimeout
                                }
                                is FrameResult.Terminal -> { match=null; reducer=null; return@withTimeout }
                                is FrameResult.Reconnect -> {full=true;throw IOException("Resynchronizing")}
                                FrameResult.Unsupported -> {mutable.value=Screen.Watching(id,name,message="This game requires a newer Colony app.");return@withTimeout}
                                FrameResult.Ignored -> Unit
                            }
                            is SocketEvent.Failed -> throw ApiFailure(msg.status?:503)
                            is SocketEvent.Closed -> break
                        }
                    }
                }
                if(parser.state.ended=="finished" || (mutable.value as? Screen.Watching)?.message=="This game requires a newer Colony app.")return
                if(match==null){connection?.close();homeLoop(name);return}
            }catch(_:AuthorizationExpired){pairLoop();return}
             catch(_:TimeoutCancellationException){ }
             catch(e:CancellationException){throw e}
             catch(e:ApiFailure) {
                 if(e.status in setOf(403,404,410)){match=null;reducer=null;connection?.close();homeLoop(name);return}
                if(e.status==409){mutable.value=Screen.Watching(id,name,parser.state.takeIf{it.publicSnapshot!=null},message="Leave your player game before watching.");return}
                 if(e.status==401)try{session.current(true)}catch(_:AuthorizationExpired){pairLoop();return}
                 backoff=maxOf(backoff,e.retrySeconds?:1)
             }
             catch(_:Exception){ }
             finally {connection?.close()}
            mutable.value=Screen.Watching(id,name,parser.state.takeIf{it.publicSnapshot!=null},message="Reconnecting…")
            delay(backoff.coerceAtMost(60)*1000L+Random.nextLong(0,500));backoff=(backoff*2).coerceAtMost(60)
        }
    }
    fun leave(){
        val w=mutable.value as? Screen.Watching?:return
        match=null; reducer=null
        replace{
            try{authorized{service.leave(w.id,it.access)}}catch(_:AuthorizationExpired){pairLoop();return@replace}
            catch(e:CancellationException){throw e}catch(_:Exception){}
            homeLoop(w.name)
        }
    }
}
