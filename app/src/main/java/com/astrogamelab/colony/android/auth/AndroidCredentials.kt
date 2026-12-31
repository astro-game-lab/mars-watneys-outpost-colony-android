package com.astrogamelab.colony.android.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.astrogamelab.colony.network.CredentialStore
import com.astrogamelab.colony.protocol.NativeGrant
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AndroidCredentials(context: Context):CredentialStore {
    private val file=AtomicFile(File(context.noBackupFilesDir,"spectator-session.v1"))
    private val alias="colony.spectator.session.v1"
    private fun key(create:Boolean):SecretKey? {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing=ks.getKey(alias,null) as? SecretKey
        if(existing!=null||!create)return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    override fun read():NativeGrant? {
        if(!file.baseFile.exists())return null
        return try {
            val secret=key(false)?:return null
            val bytes=file.readFully()
            require(bytes.size in 30..8192 && bytes[0].toInt()==1)
            val iv=bytes.copyOfRange(1,13)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,iv))
            val plaintext=cipher.doFinal(bytes,13,bytes.size-13)
            try { Json.decodeFromString<NativeGrant>(plaintext.decodeToString()) } finally { plaintext.fill(0) }
        } catch(_:Exception){clear();null}
    }
    override fun write(grant:NativeGrant){
        val secret=requireNotNull(key(true))
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,secret)}
        val plain=Json.encodeToString(grant).encodeToByteArray()
        val sealed=try { cipher.doFinal(plain) } finally { plain.fill(0) }
        val iv=cipher.iv;require(iv.size==12)
        val output=file.startWrite()
        try{output.write(byteArrayOf(1));output.write(iv);output.write(sealed);file.finishWrite(output)}
        catch(e:Exception){file.failWrite(output);throw e}
    }
    override fun clear(){file.delete()}
}
