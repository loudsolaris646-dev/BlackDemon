package online.blackdemon.app.data

import okhttp3.OkHttpClient
import online.blackdemon.app.core.BD
import java.util.concurrent.TimeUnit

object Net {
    /** Общий клиент; редиректы запрещены — никаких переходов на чужие домены. */
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val r = chain.request()
            chain.proceed(if (r.header("User-Agent") == null) r.newBuilder().header("User-Agent", BD.USER_AGENT).build() else r)
        }
        .build()
}
