package dev.brahmkshatriya.echo.extensions.scripting

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * 基于 WebView 的 JavaScript 脚本执行引擎
 * 使用 withContext(Dispatchers.Main) 确保 WebView 在主线程创建，
 * onPageFinished 回调确保 JS 环境就绪后返回
 */
class ScriptEngine(private val context: Context) {

    private var webView: WebView? = null

    @Volatile
    private var initialized = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * 初始化引擎，在主线程创建 WebView 并加载脚本
     * 等待 onPageFinished 确保 JS 环境就绪，超时后销毁 WebView 以防泄漏
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun init(script: String) {
        if (initialized) return

        withContext(Dispatchers.Main) {
            if (initialized) return@withContext

            val wv = WebView(context.applicationContext)
            // 取消路径与 catch 路径可能都触发销毁，统一在主线程只销毁一次
            var destroyed = false
            fun destroyOnce() {
                mainHandler.post {
                    if (destroyed) return@post
                    destroyed = true
                    wv.destroy()
                }
            }
            try {
                withTimeout(INIT_TIMEOUT_MS) {
                    suspendCancellableCoroutine<Unit> { cont ->
                        // 超时或取消时销毁 WebView 防泄漏
                        cont.invokeOnCancellation { destroyOnce() }
                        wv.apply {
                            settings.javaScriptEnabled = true
                            settings.allowContentAccess = false
                            settings.allowFileAccess = false
                            addJavascriptInterface(ScriptBridge(), "EchoBridge")
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    // onPageFinished 可能多次回调，只处理第一次
                                    if (!cont.isActive) return
                                    webView = this@apply
                                    initialized = true
                                    cont.resume(Unit)
                                }
                            }
                        }
                        val html = buildHtml(script)
                        wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    }
                }
            } catch (e: Exception) {
                destroyOnce()
                throw e
            }
        }
    }

    /**
     * 在主线程调用 JS 函数，带超时防止永久挂起
     * @param required 函数缺失时是否抛出异常；false 时缺失返回 null
     */
    suspend fun callFunction(
        functionName: String,
        argJson: String? = null,
        required: Boolean = false
    ): String? {
        if (!initialized) throw IllegalStateException("ScriptEngine not initialized")
        // 转义函数名防止 JS 注入
        val safeName = functionName.replace("'", "\\'")

        val result = withTimeout(CALL_TIMEOUT_MS) {
            suspendCancellableCoroutine<String?> { cont ->
                mainHandler.post {
                    // destroy() 可能已执行，复检避免使用已销毁的 WebView
                    val wv = webView ?: run {
                        if (cont.isActive) cont.resume(null)
                        return@post
                    }
                    if (!initialized) {
                        if (cont.isActive) cont.resume(null)
                        return@post
                    }
                    val escapedArg = argJson?.let {
                        it.replace("\\", "\\\\")
                            .replace("'", "\\'")
                            .replace("\n", "\\n")
                            .replace("\r", "\\r")
                            .replace("\u2028", "\\u2028")
                            .replace("\u2029", "\\u2029")
                    }
                    val js = if (escapedArg != null) {
                        "__echoCall__('$safeName', '$escapedArg')"
                    } else {
                        "__echoCall__('$safeName')"
                    }
                    wv.evaluateJavascript(js) { result ->
                        if (!cont.isActive) return@evaluateJavascript
                        if (result == "null") {
                            cont.resume(null)
                            return@evaluateJavascript
                        }
                        cont.resume(result)
                    }
                }
            }
        }

        val obj = result?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (obj != null) {
            if (obj.has("__error__")) throw RuntimeException(obj.optString("__error__"))
            if (obj.has("__missing__")) {
                if (required) throw RuntimeException("script function missing: $functionName")
                return null
            }
        }
        return result
    }

    /**
     * 销毁引擎，重置状态以便重新初始化
     */
    fun destroy() {
        initialized = false
        mainHandler.post {
            webView?.destroy()
            webView = null
        }
    }

    /**
     * JS ↔ Kotlin 桥接接口
     * 在 WebView 内部线程执行（可以阻塞）
     */
    inner class ScriptBridge {

        @JavascriptInterface
        fun httpGet(url: String, headersJson: String? = null): String {
            return runCatching {
                val builder = Request.Builder().url(url).get()
                headersJson?.let { parseHeaders(it) }?.forEach { (k, v) ->
                    builder.header(k, v)
                }
                client.newCall(builder.build()).execute().use { it.body?.string() ?: "" }
            }.getOrElse { "EchoError: ${it.message}" }
        }

        @JavascriptInterface
        fun httpPost(url: String, body: String, headersJson: String? = null): String {
            return runCatching {
                val mediaType = "application/json".toMediaType()
                val requestBody = body.toRequestBody(mediaType)
                val builder = Request.Builder().url(url).post(requestBody)
                headersJson?.let { parseHeaders(it) }?.forEach { (k, v) ->
                    builder.header(k, v)
                }
                client.newCall(builder.build()).execute().use { it.body?.string() ?: "" }
            }.getOrElse { "EchoError: ${it.message}" }
        }

        @JavascriptInterface
        fun log(message: String) {
            android.util.Log.d("ScriptEngine", message)
        }
    }

    private fun parseHeaders(json: String): Map<String, String> {
        return runCatching {
            val obj = JSONObject(json)
            obj.keys().asSequence().associateWith { obj.getString(it) }
        }.getOrDefault(emptyMap())
    }

    companion object {
        private const val INIT_TIMEOUT_MS = 15_000L // 初始化超时 15 秒
        private const val CALL_TIMEOUT_MS = 60_000L // 函数调用超时 60 秒

        private fun buildHtml(script: String): String {
            val escapedScript = script
                .replace("\\", "\\\\")
                .replace("`", "\\`")
                .replace("\$", "\\$")
                // 转义 </script> 防止提前关闭 script 标签
                .replace("</script>", "<\\/script>")
                .replace("</Script>", "<\\/Script>")
                .replace("</SCRIPT>", "<\\/SCRIPT>")

            return """
<!DOCTYPE html>
<html><head><meta charset="UTF-8"></head><body>
<script>
// User Script
$escapedScript

// Echo Bridge API
var http = {
  get: function(url, headers) {
    return EchoBridge.httpGet(url, headers ? JSON.stringify(headers) : null);
  },
  post: function(url, body, headers) {
    return EchoBridge.httpPost(url, body, headers ? JSON.stringify(headers) : null);
  }
};

var echo = {
  log: function(msg) { EchoBridge.log(String(msg)); }
};

var json = JSON;

function __echoCall__(name, argJson) {
  var fn = window[name];
  if (typeof fn !== 'function') return {__missing__: true};
  try {
    var arg = argJson !== undefined ? JSON.parse(argJson) : undefined;
    var result = fn(arg);
    // 兼容 return json.stringify(...) 的写法：还原成对象后再交给
    // evaluateJavascript 做唯一一次 JSON 编码，Kotlin 端只剥一层引号
    if (typeof result === 'string') {
      try { result = JSON.parse(result); } catch (e) {}
    }
    return result;
  } catch(e) {
    echo.log('Error in ' + name + ': ' + e.message);
    return {__error__: e.message};
  }
}

</script>
</body></html>
"""
        }
    }
}
