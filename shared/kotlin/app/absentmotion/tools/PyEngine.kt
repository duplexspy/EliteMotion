package app.absentmotion.tools

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal object PyEngine {
    private val loaded: Boolean by lazy { runCatching { System.loadLibrary("ampy") }.isSuccess }
    @Volatile private var handler: ((JSONObject) -> String)? = null
    @Volatile private var rawHandler: ((String) -> String)? = null
    @Volatile private var configuredLibs: List<String> = emptyList()
    @Volatile private var configuredHome: String = ""
    @Volatile private var started = false

    @JvmStatic private external fun nativeStart(libs: Array<String>, home: String): String?
    @JvmStatic private external fun nativeRun(code: String): Int

    @Synchronized
    fun configure(libs: List<String>, home: String) {
        configuredLibs = libs
        configuredHome = home
    }

    fun isAvailable(): Boolean {
        if (started) return true
        if (!loaded) return false
        val libs = configuredLibs
        val home = configuredHome
        return libs.isNotEmpty() && home.isNotEmpty() && libs.all { File(it).isFile } && File(home).isDirectory
    }

    @Synchronized
    fun start(libs: List<String>, home: String, boot: String) {
        configuredLibs = libs
        configuredHome = home
        if (started) return
        check(loaded) { "the downloader library is missing" }
        nativeStart(libs.toTypedArray(), home)?.let { error(it) }
        if (boot.isNotEmpty()) check(nativeRun(boot) == 0) { "the downloader did not start" }
        started = true
    }

    @Synchronized
    fun run(code: String, handle: (JSONObject) -> String): Int {
        handler = handle
        rawHandler = null
        try {
            return nativeRun(code)
        } finally {
            handler = null
        }
    }

    @Synchronized
    fun runTool(code: String, globalsJson: String, onCall: (String) -> String): String {
        if (!started) {
            val libs = configuredLibs
            val home = configuredHome
            if (!loaded || libs.isEmpty() || home.isEmpty() || !libs.all { File(it).isFile } || !File(home).isDirectory) {
                return JSONObject()
                    .put("ok", false)
                    .put("error", "Python runtime is not available")
                    .put("stdout", "")
                    .put("stderr", "")
                    .put("result", JSONObject.NULL)
                    .toString()
            }
            try {
                start(libs, home, "")
            } catch (e: Throwable) {
                return JSONObject()
                    .put("ok", false)
                    .put("error", e.message ?: "Python failed to start")
                    .put("stdout", "")
                    .put("stderr", "")
                    .put("result", JSONObject.NULL)
                    .toString()
            }
        }
        val codeB64 = Base64.encodeToString(code.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val globalsB64 = Base64.encodeToString(globalsJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val wrapper = """
import base64 as _b64, ctypes as _ct, io as _io, json as _json, sys as _sys, traceback as _tb
_am_lib = _ct.CDLL(None if _sys.platform == 'ios' else 'libampy.so')
_am_lib.am_call.restype = _ct.c_void_p
_am_lib.am_call.argtypes = [_ct.c_char_p]
_am_lib.am_free.argtypes = [_ct.c_void_p]
def _am_bridge(payload):
    _text = payload if isinstance(payload, str) else _json.dumps(payload, default=str)
    _ptr = _am_lib.am_call(_text.encode('utf-8'))
    if not _ptr:
        return ''
    try:
        return _ct.string_at(_ptr).decode('utf-8', 'replace')
    finally:
        _am_lib.am_free(_ptr)
_out_buf = _io.StringIO()
_err_buf = _io.StringIO()
_old_out, _old_err = _sys.stdout, _sys.stderr
_sys.stdout, _sys.stderr = _out_buf, _err_buf
_res_obj = {'ok': False, 'stdout': '', 'stderr': '', 'result': None, 'error': None}
try:
    _g_raw = _b64.b64decode('$globalsB64').decode('utf-8')
    _g_data = _json.loads(_g_raw) if _g_raw.strip() else {}
    _ns = {'__name__': '__main__', '__builtins__': __builtins__, 'am_call': _am_bridge, 'am_input': _g_data}
    if isinstance(_g_data, dict):
        for _k, _v in _g_data.items():
            if isinstance(_k, str) and not _k.startswith('__'):
                _ns[_k] = _v
    _src = _b64.b64decode('$codeB64').decode('utf-8')
    exec(compile(_src, 'main.py', 'exec'), _ns, _ns)
    _res_obj['ok'] = True
    _res_obj['result'] = _ns.get('result', None)
except BaseException:
    _res_obj['ok'] = False
    _res_obj['error'] = _tb.format_exc()
finally:
    _sys.stdout, _sys.stderr = _old_out, _old_err
    _res_obj['stdout'] = _out_buf.getvalue()
    _res_obj['stderr'] = _err_buf.getvalue()
    _am_bridge(_json.dumps({'__am_py_result__': True, 'payload': _res_obj}, default=str))
""".trimIndent()
        var captured: String? = null
        rawHandler = { raw ->
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (parsed != null && parsed.optBoolean("__am_py_result__", false)) {
                captured = parsed.optJSONObject("payload")?.toString()
                ""
            } else {
                onCall(raw)
            }
        }
        handler = null
        try {
            val status = nativeRun(wrapper)
            return captured ?: JSONObject()
                .put("ok", status == 0)
                .put("error", if (status == 0) JSONObject.NULL else "Python execution failed ($status)")
                .put("stdout", "")
                .put("stderr", "")
                .put("result", JSONObject.NULL)
                .toString()
        } finally {
            rawHandler = null
        }
    }

    @Keep
    @JvmStatic
    fun call(request: ByteArray): ByteArray {
        val raw = String(request, Charsets.UTF_8)
        val rawCb = rawHandler
        if (rawCb != null) {
            val answer = try {
                rawCb.invoke(raw)
            } catch (e: Exception) {
                Log.w("AMDownloader", "callback failed", e)
                ""
            }
            return answer.toByteArray(Charsets.UTF_8)
        }
        val message = runCatching { JSONObject(raw) }.getOrNull() ?: return ByteArray(0)
        val answer = try {
            handler?.invoke(message).orEmpty()
        } catch (e: Exception) {
            Log.w("AMDownloader", "callback failed", e)
            ""
        }
        return answer.toByteArray(Charsets.UTF_8)
    }
}

internal class WebViewJs(context: Context) : AutoCloseable {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var view: WebView? = null
    @Volatile private var ready = CountDownLatch(1)
    @Volatile private var done = CountDownLatch(1)

    @SuppressLint("SetJavaScriptEnabled")
    private fun open() {
        if (view != null) return
        ready = CountDownLatch(1)
        view = WebView(app).apply {
            settings.javaScriptEnabled = true
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { ready.countDown() }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    if (this@WebViewJs.view === view) this@WebViewJs.view = null
                    view?.destroy()
                    ready.countDown()
                    done.countDown()
                    return true
                }
            }
            loadUrl("about:blank")
        }
    }

    fun run(code: String, timeoutSeconds: Long = 90): String {
        val opened = CountDownLatch(1)
        main.post { runCatching { open() }; opened.countDown() }
        check(opened.await(15, TimeUnit.SECONDS) && ready.await(15, TimeUnit.SECONDS)) { "the JavaScript engine did not start" }
        val finished = CountDownLatch(1).also { done = it }
        var answer: String? = null
        main.post {
            val target = view
            if (target == null) finished.countDown() else target.evaluateJavascript(wrap(code)) { value -> answer = value; finished.countDown() }
        }
        check(finished.await(timeoutSeconds, TimeUnit.SECONDS)) { "the JavaScript engine took too long" }
        val decoded = answer?.let { runCatching { JSONTokener(it).nextValue() }.getOrNull() }
        return decoded as? String ?: error("the JavaScript engine gave no answer")
    }

    override fun close() {
        main.post {
            view?.destroy()
            view = null
        }
    }

    private fun wrap(code: String) = "(function(){var out=null;var console={log:function(s){out=String(s);},error:function(){},warn:function(){},info:function(){},debug:function(){}};" +
        "try{\n$code\n}catch(e){return JSON.stringify({type:'error',error:String(e&&e.stack||e)});}" +
        "if(out){try{var o=JSON.parse(out);delete o.preprocessed_player;out=JSON.stringify(o);}catch(e){}}return out;})()"
}
