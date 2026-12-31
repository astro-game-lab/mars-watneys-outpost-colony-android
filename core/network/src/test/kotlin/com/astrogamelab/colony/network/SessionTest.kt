package com.astrogamelab.colony.network

import com.astrogamelab.colony.protocol.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    private fun token(c:Char)=c.toString().repeat(64)
    private val challenge=DeviceChallenge("01234567",token('a'),600,5,"https://colony-tv-auth.astrogamelab.workers.dev/api/spectator/v1/device/pair","https://colony-tv-auth.astrogamelab.workers.dev/api/spectator/v1/device/pair?code=01234567&proof="+token('b'))
    private fun grant(expires:Long,access:Char='c',refresh:Char='d',grantEnd:Long=1_000_000L)=NativeGrant("Comet247",expires,grantEnd,token(access),token(refresh))
    private class Storage(var saved:NativeGrant?):CredentialStore{
        override fun read()=saved
        override fun write(grant:NativeGrant){saved=grant}
        override fun clear(){saved=null}
    }
    private class Fake(val challenge:DeviceChallenge,var reply:NativeGrant):SpectatorService{
        var refreshes=0;var denied=false
        override suspend fun startDevice(resume:String?)=challenge
        override suspend fun deviceStatus(challenge:DeviceChallenge)=PairStatus.Authorized(reply)
        override suspend fun refresh(token:String):NativeGrant {refreshes++; if(denied)throw ApiFailure(401);return reply}
        override suspend fun home(access:String)=HomeState(reply.name)
        override suspend fun admit(id:String,access:String)=error("unused")
        override suspend fun reject(id:String,access:String)=Unit
        override suspend fun leave(id:String,access:String)=Unit
        override fun stream(id:String,since:Long,ticket:String,access:String):WatchConnection=error("unused")
    }
    @Test fun singleFlightRefreshPersistAndExpiry()=runTest{
        var now=100_000L
        val store=Storage(grant(110_000))
        val api=Fake(challenge,grant(800_000,'e','f'))
        val mgr=SessionManager(api,store,TimeSource{now},StandardTestDispatcher(testScheduler))
        assertEquals(listOf(token('e'),token('e')),(1..2).map{async{mgr.current().access}}.awaitAll())
        assertEquals(1,api.refreshes);assertEquals(token('f'),store.saved!!.refresh)
        now=1_000_001
        try{mgr.current();fail("Expired grant accepted")}catch(_:AuthorizationExpired){}
        assertNull(store.saved)
    }
    @Test fun finalGrantIntervalDoesNotRotateRepeatedly()=runTest{
        var now=950_000L
        val finalGrant=grant(1_000_000,grantEnd=1_000_000)
        val store=Storage(finalGrant)
        val api=Fake(challenge,finalGrant)
        val mgr=SessionManager(api,store,TimeSource{now},StandardTestDispatcher(testScheduler))
        repeat(100){assertEquals(finalGrant,mgr.current())}
        assertEquals(0,api.refreshes)
        now=1_000_000
        try{mgr.current();fail("Expired final grant accepted")}catch(_:AuthorizationExpired){}
        assertNull(store.saved)
    }
    @Test fun definitiveUnauthorizedClearsOtherwisePreserves()=runTest{
        val store=Storage(grant(110_000))
        val api=Fake(challenge,grant(800_000,'e','f'));api.denied=true
        val mgr=SessionManager(api,store,TimeSource{100_000},StandardTestDispatcher(testScheduler))
        try{mgr.current();fail("Revocation accepted")}catch(_:AuthorizationExpired){}
        assertNull(store.saved)
        assertEquals(challenge,mgr.start())
        assertTrue(mgr.claim(challenge) is PairStatus.Authorized)
        assertEquals("Comet247",store.saved!!.name)
    }
    @Test fun actualHttpNoEmailAndExactTransport()=runTest {
        val server=MockWebServer()
        server.start()
        try{
            val client=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
            val api=SpectatorApi(server.url("/api/spectator/v1/"),"colony-tv-auth.astrogamelab.workers.dev",client,true)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"01234567","device":"${token('a')}","expiresIn":600,"interval":5,"verificationUrl":"${challenge.verificationUrl}","verificationUrlComplete":"${challenge.verificationUrlComplete}"}"""))
            assertEquals(challenge,api.startDevice())
            val request=server.takeRequest()
            assertEquals("/api/spectator/v1/auth/device/start",request.path)
            assertEquals("application/json",request.getHeader("Content-Type"))
            assertEquals("""{"mode":"qr"}""",request.body.readUtf8())
            assertNull(request.getHeader("Cookie"));assertNull(request.getHeader("Authorization"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"pending":true,"interval":5}"""))
            assertEquals(PairStatus.Pending(5),api.deviceStatus(challenge))
            val status=server.takeRequest();assertTrue(status.body.readUtf8().contains(token('a')))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"name":"Comet247","watchable":[],"watchInvites":[]}"""))
            assertEquals("Comet247",api.home(token('c')).name)
            assertEquals("Bearer "+token('c'),server.takeRequest().getHeader("Authorization"))
        }finally{server.shutdown()}
    }
}
