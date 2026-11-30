package it.matcive.haframe

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

/**
 * Connessioni HTTPS che funzionano anche su Android 6: il sistema non conosce le autorità radice
 * più recenti (es. ISRG Root X1 di Let's Encrypt, Google Trust Services, USERTrust/Sectigo,
 * DigiCert G2/G3) usate da GitHub, Cloudflare, Nabu Casa ecc. Ai certificati di sistema si aggiungono quelli in res/raw/extra_roots.pem.
 * La verifica (catena e nome host) resta quella standard: nessun certificato viene ignorato.
 */
object Tls {

    @Volatile private var factory: SSLSocketFactory? = null

    fun open(ctx: Context, url: String, timeoutMs: Int = 15_000): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        if (conn is HttpsURLConnection) conn.sslSocketFactory = socketFactory(ctx)
        return conn
    }

    /**
     * Un solo archivio di fiducia = certificati di sistema + quelli inclusi nell'app,
     * verificato dal TrustManager standard di Android (nessuna logica di verifica personalizzata).
     */
    @Synchronized
    fun socketFactory(ctx: Context): SSLSocketFactory {
        factory?.let { return it }
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        val system = KeyStore.getInstance("AndroidCAStore").apply { load(null, null) }
        for (alias in system.aliases()) {
            system.getCertificate(alias)?.let { ks.setCertificateEntry("sys:$alias", it) }
        }
        val cf = CertificateFactory.getInstance("X.509")
        ctx.resources.openRawResource(R.raw.extra_roots).use { input ->
            cf.generateCertificates(input).forEachIndexed { i, c -> ks.setCertificateEntry("extra:$i", c) }
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(ks)
        val sc = SSLContext.getInstance("TLS")
        sc.init(null, tmf.trustManagers, null)
        return sc.socketFactory.also { factory = it }
    }
}
