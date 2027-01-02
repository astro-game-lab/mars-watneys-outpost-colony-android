package com.astrogamelab.colony.network

import com.astrogamelab.colony.protocol.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Optional test against actual isolated upstream Workers, not a mocked API. */
class LocalGatewayTest {
    @Test fun nativeQrHomeAdmissionSocketAndRefresh() = runBlocking {
        val port=System.getenv("COLONY_LOCAL_GATEWAY_PORT")
        assumeTrue(!port.isNullOrBlank())
        val api=SpectatorApi("http://127.0.0.1:$port/api/spectator/v1/".toHttpUrl(),"colony.example.invalid",OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build(),true)
        val c=api.startDevice()
        delay(5200)
        val grant=(api.deviceStatus(c) as PairStatus.Authorized).grant
        assertEquals(grant.name,api.home(grant.access).name)
        val homes=api.home(grant.access)
        assertEquals(2,homes.watchInvites.size)
        val rejected=homes.watchInvites.single{it.config.gameType=="base"}
        api.reject(rejected.id,grant.access)
        assertFalse(api.home(grant.access).watchable.any{it.id==rejected.id})
        val privateGame=homes.watchInvites.single{it.config.gameType=="discovery"}
        assertTrue(privateGame.`private`)
        val privateAdmission=api.admit(privateGame.id,grant.access)
        assertEquals(privateGame.id,privateAdmission.id)
        assertFalse(api.home(grant.access).watchInvites.any{it.id==privateGame.id})
        // Verify a real private Discovery invitation admits the read-only
        // WebSocket stream, not merely the home/ticket endpoint.
        val privateParser=PublicFrameReducer(privateGame.id)
        val privateSocket=api.stream(privateGame.id,0,privateAdmission.ticket,grant.access)
        try{
            withTimeout(15000){
                for(event in privateSocket.messages)when(event){
                    is SocketEvent.Text->when(val result=privateParser.accept(event.data)){
                        is FrameResult.Applied->{
                            val view=requireNotNull(result.state.publicSnapshot).view
                            assertEquals(6,view.version)
                            assertEquals("discovery",view.config.gameType)
                            assertNotNull(view.discovery)
                            assertTrue(view.actions.isEmpty())
                            break
                        }
                        is FrameResult.Reconnect->fail(result.reason)
                        FrameResult.Unsupported->fail("Unsupported private Discovery profile")
                        else->Unit
                    }
                    is SocketEvent.Failed->fail("Private Discovery WebSocket failed: ${event.status}")
                    else->Unit
                }
            }
            assertNotNull(privateParser.state.publicSnapshot)
        }finally{privateSocket.close()}
        val publicGames=homes.watchable.filter{!it.`private`}
        assertEquals(setOf("base","discovery"),publicGames.map{it.config.gameType}.toSet())
        for(game in publicGames){
            val admission=api.admit(game.id,grant.access)
            val parser=PublicFrameReducer(game.id)
            val socket=api.stream(game.id,0,admission.ticket,grant.access)
            var firstSeq=-1L
            try{
                withTimeout(15000){
                    for(event in socket.messages)when(event){
                        is SocketEvent.Text->when(val result=parser.accept(event.data)){
                            is FrameResult.Applied->{
                                val snapshot=requireNotNull(result.state.publicSnapshot)
                                assertTrue(snapshot.view.actions.isEmpty())
                                assertEquals(game.config.gameType,snapshot.view.config.gameType)
                                if(game.config.gameType=="discovery"){
                                    assertEquals(6,snapshot.view.version)
                                    assertNotNull(snapshot.view.discoveryGeometry)
                                    assertNotNull(snapshot.view.discovery)
                                    assertEquals(setOf("liberation","recovery","innovation"),snapshot.view.discovery!!.missions.keys)
                                }
                                if(firstSeq<0)firstSeq=result.state.seq
                                else if(result.state.seq>firstSeq)break
                            }
                            is FrameResult.Reconnect->fail(result.reason)
                            FrameResult.Unsupported->fail("Unsupported profile")
                            else->Unit
                        }
                        is SocketEvent.Failed->fail("WebSocket failed: ${event.status}")
                        else->Unit
                    }
                }
                assertNotNull(parser.state.publicSnapshot)
                assertTrue(parser.state.seq>firstSeq)
            }finally{socket.close()}
            val again=api.admit(game.id,grant.access)
            val reconnect=api.stream(game.id,parser.state.seq,again.ticket,grant.access)
            try{
                withTimeout(10000){for(e in reconnect.messages)if(e is SocketEvent.Text&&parser.accept(e.data) is FrameResult.Applied)break}
            }finally{reconnect.close()}
            api.leave(game.id,grant.access)
        }
        assertTrue(api.home(grant.access).watchable.any{it.id==privateGame.id})
        val fresh=api.refresh(grant.refresh)
        assertEquals(grant.name,fresh.name)
        assertEquals(grant.name,api.home(fresh.access).name)
    }
}
