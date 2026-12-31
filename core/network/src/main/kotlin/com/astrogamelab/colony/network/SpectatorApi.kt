package com.astrogamelab.colony.network

import com.astrogamelab.colony.protocol.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val GATEWAY = "https://colony-spectator.astrogamelab.workers.dev/api/spectator/v1/"
private const val APPROVAL_HOST = "colony-tv-auth.astrogamelab.workers.dev"
private const val MAX_RESPONSE = 2 * 1024 * 1024L
private val TOKEN = Regex("[a-f0-9]{64}")
private val CODE = Regex("[0-9]{8}")
private val media = "application/json".toMediaType()
internal val WireJson = Json { ignoreUnknownKeys = true; explicitNulls = false; isLenient = false }
class ApiFailure(val status: Int, val retrySeconds: Int? = null) : IOException("Spectator service returned HTTP $status")

sealed interface PairStatus {
    data class Pending(val interval: Int) : PairStatus
    data class Authorized(val grant: NativeGrant) : PairStatus
}
sealed interface SocketEvent {
    data object Open : SocketEvent
    data class Text(val data: String) : SocketEvent
    data class Closed(val code: Int) : SocketEvent
    data class Failed(val status: Int?) : SocketEvent
}
interface WatchConnection {
    val messages: kotlinx.coroutines.channels.ReceiveChannel<SocketEvent>
    fun close()
}
interface SpectatorService {
    suspend fun startDevice(resume: String? = null): DeviceChallenge
    suspend fun deviceStatus(challenge: DeviceChallenge): PairStatus
    suspend fun refresh(token: String): NativeGrant
    suspend fun home(access: String): HomeState
    suspend fun admit(id: String, access: String): Admission
    suspend fun reject(id: String, access: String)
    suspend fun leave(id: String, access: String)
    fun stream(id: String, since: Long, ticket: String, access: String): WatchConnection
}

/** Production endpoints fixed, TLS only, no web cookies, player routes or redirects. */
class SpectatorApi internal constructor(
    private val base: HttpUrl, private val approvalHost: String,
    private val client: OkHttpClient,
    private val allowLoopback: Boolean
) : SpectatorService {
    constructor() : this(GATEWAY.toHttpUrl(), APPROVAL_HOST, OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(12,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
        .writeTimeout(15,TimeUnit.SECONDS).pingInterval(25,TimeUnit.SECONDS).build(), false)

    init {
        require(base.isHttps || allowLoopback && base.host in setOf("localhost","127.0.0.1"))
        require(base.encodedPath.endsWith("/api/spectator/v1/") && base.query==null && base.fragment==null)
        require(!client.followRedirects && !client.followSslRedirects)
    }
    private fun endpoint(path:String): HttpUrl {
        require(path in setOf("auth/device/start","auth/device/status","auth/refresh","home","admit","reject","leave","stream"))
        return requireNotNull(base.resolve(path))
    }
    private fun validatedToken(t:String): String = t.also { require(TOKEN.matches(it)) }
    private fun match(id:String): String = id.also { require(it.isNotBlank() && it.length<=160) }
    private suspend fun post(path:String,b:JsonObject,access:String?=null):JsonObject {
        val bytes=b.toString().encodeToByteArray()
        require(bytes.size in 1..4096)
        val builder=Request.Builder().url(endpoint(path)).post(bytes.toRequestBody(media))
            .header("Content-Type","application/json").header("Cache-Control","no-store")
        if(access!=null)builder.header("Authorization","Bearer "+validatedToken(access))
        return suspendCancellableCoroutine { cont ->
            val call=client.newCall(builder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object:Callback {
                override fun onFailure(call:Call,e:IOException) { if(cont.isActive)cont.resumeWithException(IOException("Spectator connection unavailable",e)) }
                override fun onResponse(call:Call,response:Response) {
                    try {
                        val obj=response.use {
                            if(!it.isSuccessful)throw ApiFailure(it.code,it.header("Retry-After")?.toIntOrNull()?.coerceIn(1,300))
                            val source=it.body?.source()?:throw IOException("Empty response")
                            val buffer=Buffer()
                            var size=0L
                            while(true){
                                val n=source.read(buffer, minOf(8192L,MAX_RESPONSE-size+1))
                                if(n<0)break
                                size+=n
                                if(size>MAX_RESPONSE)throw IOException("Public response too large")
                            }
                            WireJson.parseToJsonElement(buffer.readUtf8()).jsonObject
                        }
                        if(cont.isActive)cont.resume(obj)
                    }catch(e:Exception){if(cont.isActive)cont.resumeWithException(e)}
                }
            })
        }
    }
    private fun validatedChallenge(c:DeviceChallenge):DeviceChallenge {
        require(CODE.matches(c.code)&&TOKEN.matches(c.device)&&c.expiresIn in 1..600&&c.interval in 1..60)
        val complete=c.verificationUrlComplete.toHttpUrl()
        val root=c.verificationUrl.toHttpUrl()
        require(complete.isHttps&&root.isHttps&&complete.host==approvalHost&&root.host==approvalHost)
        require(complete.port==443&&root.port==443&&complete.encodedPath=="/api/spectator/v1/device/pair"&&root.encodedPath==complete.encodedPath&&root.query==null)
        require(complete.queryParameterValues("code")==listOf(c.code)&&complete.queryParameterNames==setOf("code","proof"))
        require(TOKEN.matches(complete.queryParameter("proof").orEmpty())&&complete.queryParameter("proof")!=c.device)
        require(!c.verificationUrlComplete.contains(c.device)&&complete.username.isEmpty()&&complete.password.isEmpty()&&complete.fragment==null)
        return c
    }
    private fun grant(g:NativeGrant):NativeGrant {
        require(TOKEN.matches(g.access)&&TOKEN.matches(g.refresh)&&g.access!=g.refresh&&g.expiresAt>0&&g.grantExpiresAt>=g.expiresAt)
        require(g.name.matches(Regex("[A-Za-z]{1,9}[0-9]{3,5}")))
        return g
    }
    override suspend fun startDevice(resume:String?):DeviceChallenge = validatedChallenge(WireJson.decodeFromJsonElement(post("auth/device/start",buildJsonObject {
        put("mode","qr");if(resume!=null)put("resume",validatedToken(resume))
    })))
    override suspend fun deviceStatus(challenge:DeviceChallenge):PairStatus {
        val result=post("auth/device/status",buildJsonObject {put("code",challenge.code);put("device",validatedToken(challenge.device))})
        return if(result["pending"]?.jsonPrimitive?.booleanOrNull==true)
            PairStatus.Pending((result["interval"]?.jsonPrimitive?.intOrNull?:challenge.interval).coerceIn(1,60))
        else PairStatus.Authorized(grant(WireJson.decodeFromJsonElement(result)))
    }
    override suspend fun refresh(token:String):NativeGrant = grant(WireJson.decodeFromJsonElement(post("auth/refresh",buildJsonObject{put("refresh",validatedToken(token))})))
    override suspend fun home(access:String):HomeState = WireJson.decodeFromJsonElement(post("home",buildJsonObject{},access))
    override suspend fun admit(id:String,access:String):Admission = WireJson.decodeFromJsonElement<Admission>(post("admit",buildJsonObject{put("id",match(id))},access)).also {require(it.id==id&&it.protocol==1&&TOKEN.matches(it.ticket))}
    override suspend fun reject(id:String,access:String){post("reject",buildJsonObject{put("id",match(id))},access)}
    override suspend fun leave(id:String,access:String){post("leave",buildJsonObject{put("id",match(id))},access)}
    override fun stream(id:String,since:Long,ticket:String,access:String):WatchConnection {
        require(since in 0..9_007_199_254_740_991L)
        val url=endpoint("stream").newBuilder().addQueryParameter("id",match(id)).addQueryParameter("since",since.toString()).build()
        // OkHttp upgrades HTTPS to WSS. Credentials only in headers, never in URL.
        val req=Request.Builder().url(url).header("Authorization","Bearer "+validatedToken(access)).header("Sec-WebSocket-Protocol","colony.v1, ticket."+validatedToken(ticket)).build()
        val messages=Channel<SocketEvent>(capacity=128)
        val ws=client.newWebSocket(req,object:WebSocketListener(){
            private fun offer(socket:WebSocket,e:SocketEvent){if(messages.trySend(e).isFailure){socket.cancel();messages.close(IOException("Observer buffer exceeded"))}}
            override fun onOpen(webSocket:WebSocket,response:Response){
                if(response.header("Sec-WebSocket-Protocol")!="colony.v1"){webSocket.cancel();offer(webSocket,SocketEvent.Failed(null));messages.close();return}
                offer(webSocket,SocketEvent.Open)
            }
            override fun onMessage(webSocket:WebSocket,text:String){
                if(text.length>MAX_RESPONSE){webSocket.cancel();messages.close(IOException("Observer frame exceeded limit"));return}
                if(text!="pong")offer(webSocket,SocketEvent.Text(text))
            }
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){webSocket.close(1000,null)}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){offer(webSocket,SocketEvent.Closed(code));messages.close()}
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){offer(webSocket,SocketEvent.Failed(response?.code));response?.close();messages.close()}
        })
        return object:WatchConnection{
            override val messages=messages
            override fun close(){ws.close(1000,null);ws.cancel();messages.close()}
        }
    }
}
