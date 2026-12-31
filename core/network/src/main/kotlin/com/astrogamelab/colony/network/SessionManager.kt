package com.astrogamelab.colony.network

import com.astrogamelab.colony.protocol.NativeGrant
import com.astrogamelab.colony.protocol.DeviceChallenge
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

interface CredentialStore {
    fun read(): NativeGrant?
    fun write(grant: NativeGrant)
    fun clear()
}
fun interface TimeSource { fun now():Long }
class AuthorizationExpired : IOException("Reauthorization required")
/** A single serialized refresh/claim; no ambiguous concurrent rotation. */
class SessionManager(
    private val api: SpectatorService, private val store: CredentialStore,
    private val clock:TimeSource=TimeSource(System::currentTimeMillis),
    private val io:CoroutineDispatcher=Dispatchers.IO
) {
    private val mutex=Mutex()
    private var grant:NativeGrant?=null
    private var restored=false
    private var resume:String?=null

    private suspend fun restore(){
        if(!restored){
            restored=true
            grant=withContext(io){runCatching{store.read()}.getOrNull()}
        }
    }
    private suspend fun install(g:NativeGrant):NativeGrant{
        withContext(io+NonCancellable){store.write(g)}
        grant=g;resume=null;return g
    }
    /** Starts the no-input pairing. Optional resume proves no rights by itself. */
    suspend fun start():DeviceChallenge = mutex.withLock {
        restore()
        val old=grant
        if(old!=null && old.grantExpiresAt<=clock.now()){resume=old.refresh;grant=null;withContext(io){store.clear()}}
        api.startDevice(resume)
    }
    suspend fun claim(challenge:DeviceChallenge):PairStatus = mutex.withLock {
        when(val s=api.deviceStatus(challenge)) {
            is PairStatus.Pending -> s
            is PairStatus.Authorized -> PairStatus.Authorized(install(s.grant))
        }
    }
    suspend fun current(forceRefresh:Boolean=false):NativeGrant = mutex.withLock {
        restore()
        val g=grant?:throw AuthorizationExpired()
        val now=clock.now()
        if(g.grantExpiresAt<=now){
            resume=g.refresh;grant=null;withContext(io){store.clear()};throw AuthorizationExpired()
        }
        // A short access lease can rotate, but the final grant boundary cannot be extended.
        // Keep the valid final-interval token until expiry rather than repeatedly rotating it.
        if(!forceRefresh && (g.expiresAt>now+60_000 || g.expiresAt==g.grantExpiresAt))return@withLock g
        try { install(api.refresh(g.refresh)) }
        catch(e:ApiFailure){
            if(e.status==401||e.status==403||e.status==404){
                resume=null;grant=null;withContext(io){store.clear()};throw AuthorizationExpired()
            }
            throw e
        }
    }
}
