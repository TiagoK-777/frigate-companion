package io.github.frigatecompanion.data

import android.annotation.SuppressLint
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** SHA-256 do certificado em hexadecimal maiúsculo, sem separadores. */
fun X509Certificate.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(encoded).joinToString("") { "%02X".format(it) }

/** "AB12CD..." -> "AB:12:CD:..." para mostrar ao usuário. */
fun formatFingerprint(hex: String): String = hex.chunked(2).joinToString(":")

/**
 * Confia na cadeia validada pelo sistema e, além disso, num único certificado escolhido
 * pelo usuário (o autoassinado que o Frigate gera na porta 8971). Nada de "aceitar tudo":
 * um certificado diferente do fixado continua sendo recusado.
 */
@SuppressLint("CustomX509TrustManager") // delega ao validador do sistema; só soma o certificado fixado
class PinningTrustManager(private val pins: () -> Set<String>) : X509TrustManager {

    private val system: X509TrustManager = TrustManagerFactory
        .getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }
        .trustManagers
        .filterIsInstance<X509TrustManager>()
        .first()

    fun isPinned(cert: X509Certificate?): Boolean {
        val p = pins()
        return cert != null && p.isNotEmpty() && cert.sha256() in p
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        if (isPinned(chain.firstOrNull())) return
        system.checkServerTrusted(chain, authType)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        system.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

    fun sslContext(): SSLContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@PinningTrustManager), null) }

    /** Verificação normal do nome; o certificado fixado vale mesmo sem bater com o host (ex.: IP). */
    fun hostnameVerifier(): HostnameVerifier {
        val default = HttpsURLConnection.getDefaultHostnameVerifier()
        return HostnameVerifier { host, session ->
            default.verify(host, session) ||
                isPinned(runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull())
        }
    }
}

/**
 * Lê o certificado que o servidor apresenta, só com o aperto de mão TLS (nenhum dado HTTP
 * é enviado). Serve para mostrar a impressão digital antes de o usuário decidir confiar.
 */
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
fun fetchServerCertificate(host: String, port: Int): X509Certificate? {
    val capture = object : X509TrustManager {
        var chain: Array<X509Certificate>? = null
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            this.chain = chain
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            throw CertificateException()

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(capture), null) }
    (context.socketFactory.createSocket() as SSLSocket).use { socket ->
        socket.connect(InetSocketAddress(host, port), 5_000)
        socket.soTimeout = 5_000
        socket.startHandshake()
    }
    return capture.chain?.firstOrNull()
}
