package de.droidbridge.pro.adb.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random
import java.util.concurrent.TimeUnit

/**
 * Concrete [AbsAdbConnectionManager] (from libadb-android) holding our long-lived RSA key pair.
 *
 * On first start a 2048-bit RSA key pair is generated and wrapped in a self-signed X.509
 * certificate (created with BouncyCastle, no hidden-API tricks needed). Both are persisted in
 * the app's private files directory, so the Fire TV's "Allow USB debugging?" dialog only has
 * to be confirmed once — afterwards the stored public key is accepted silently.
 */
class DroidBridgeAdbManager private constructor(context: Context) : AbsAdbConnectionManager() {

    private val appContext: Context = context.applicationContext
    private val privateKey: PrivateKey
    private val certificate: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        // Long enough for the user to press "Allow" on the TV after pairing a new device,
        // short enough to fail visibly when the IP is wrong (we probe reachability first anyway).
        setTimeout(45, TimeUnit.SECONDS)
        // NOTE: do not abort on the first AUTH rejection — the TV first has to show its
        // "Allow USB debugging?" dialog and the user confirms with the remote control.

        val storedKey = readPrivateKey()
        val storedCert = readCertificate()
        if (storedKey != null && storedCert != null) {
            privateKey = storedKey
            certificate = storedCert
        } else {
            val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val cert = createSelfSignedCertificate(keyPair.public as java.security.PublicKey, keyPair.private)
            privateKey = keyPair.private
            certificate = cert
            writePrivateKey(keyPair.private)
            writeCertificate(cert)
        }
    }

    override fun getPrivateKey(): PrivateKey = privateKey

    override fun getCertificate(): Certificate = certificate

    override fun getDeviceName(): String = "DroidBridge Pro"

    private fun createSelfSignedCertificate(publicKey: java.security.PublicKey, privateKey: PrivateKey): Certificate {
        val subject = X500Name("CN=DroidBridge Pro")
        val notBefore = Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        val notAfter = Date(System.currentTimeMillis() + 3650L * 24 * 60 * 60 * 1000)
        val serial = BigInteger.valueOf((Random().nextInt().toLong() and Int.MAX_VALUE.toLong()) + 1)
        val builder = JcaX509v3CertificateBuilder(subject, serial, notBefore, notAfter, subject, publicKey)
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(privateKey)
        val holder: X509CertificateHolder = builder.build(signer)
        return JcaX509CertificateConverter().getCertificate(holder)
    }

    private fun keyFile() = File(appContext.filesDir, "adb_private.key")
    private fun certFile() = File(appContext.filesDir, "adb_cert.pem")

    private fun readPrivateKey(): PrivateKey? {
        val file = keyFile()
        if (!file.exists() || file.length() == 0L) return null
        return try {
            val bytes = file.readBytes()
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes))
        } catch (e: Exception) {
            null
        }
    }

    private fun readCertificate(): Certificate? {
        val file = certFile()
        if (!file.exists() || file.length() == 0L) return null
        return try {
            FileInputStream(file).use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun writePrivateKey(key: PrivateKey) {
        try {
            FileOutputStream(keyFile()).use { it.write(key.encoded) }
        } catch (_: Exception) {
        }
    }

    private fun writeCertificate(cert: Certificate) {
        try {
            FileOutputStream(certFile()).use { it.write(cert.encoded) }
        } catch (_: Exception) {
        }
    }

    companion object {
        @Volatile
        private var instance: DroidBridgeAdbManager? = null

        fun getInstance(context: Context): DroidBridgeAdbManager =
            instance ?: synchronized(this) {
                instance ?: DroidBridgeAdbManager(context).also { instance = it }
            }
    }
}
