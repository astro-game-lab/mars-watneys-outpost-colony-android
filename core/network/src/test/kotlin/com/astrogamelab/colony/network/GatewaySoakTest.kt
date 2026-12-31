package com.astrogamelab.colony.network

import com.astrogamelab.colony.protocol.*
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class GatewaySoakTest {
    @Test fun sustainedNativeReadOnlyStream()=runBlocking{
        val port=System.getenv("COLONY_SOAK_GATEWAY_PORT")
        assumeTrue(!port.isNullOrBlank())
        val api=SpectatorApi("http://127.0.0.1:$port/api/spectator/v1/".toHttpUrl(),"colony.example.invalid",OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build(),true)
        val c=api.startDevice();delay(5200)
        var grant=(api.deviceStatus(c) as PairStatus.Authorized).grant
        assertTrue("Synthetic grant must outlive the test window",grant.grantExpiresAt-System.currentTimeMillis()>120*60_000L)
        val game=api.home(grant.access).watchable.first{!it.`private`}
        val parser=PublicFrameReducer(game.id)
        val deadline=System.currentTimeMillis()+60*60_000L
        var frames=0;var dice=0;var reconnects=0;var renewals=0
        while(System.currentTimeMillis()<deadline){
            val now=System.currentTimeMillis()
            if(grant.expiresAt-now<65_000){grant=api.refresh(grant.refresh);renewals++;System.out.println("Credential rotation $renewals; received frames=$frames dice=$dice")}
            val admission=api.admit(game.id,grant.access)
            val socket=api.stream(game.id,parser.state.seq.coerceAtLeast(0),admission.ticket,grant.access)
            try{
                val wait=minOf(deadline-System.currentTimeMillis(),grant.expiresAt-System.currentTimeMillis()-60_000).coerceAtLeast(1000)
                withTimeoutOrNull(wait){
                    for(msg in socket.messages)when(msg){
                        is SocketEvent.Text->when(val r=parser.accept(msg.data)){
                            is FrameResult.Applied->{frames++;dice+=r.notices.count{it.type=="dice"}}
                            is FrameResult.Reconnect->fail(r.reason)
                            FrameResult.Unsupported->fail("Unexpected unsupported snapshot")
                            is FrameResult.Terminal->fail("Test room retired")
                            else->Unit
                        }
                        is SocketEvent.Failed->fail("Unexpected transport failure: ${msg.status}")
                        else->Unit
                    }
                }
            }finally{socket.close()}
            reconnects++
        }
        api.leave(game.id,grant.access)
        assertTrue("No meaningful live updates",frames>200&&dice>50)
        assertTrue("Credential rotation not exercised",renewals>=3)
        System.out.println("60-minute native stream: frames=$frames dice=$dice reconnects=$reconnects credentialRenewals=$renewals finalSeq=${parser.state.seq}")
    }
}
