package com.example.sagemcom5g

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

class RouterPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("sagemcom_prefs", Context.MODE_PRIVATE)

    var routerIp: String
        get() = prefs.getString("ip", "http://192.168.1.1") ?: "http://192.168.1.1"
        set(value) = prefs.edit().putString("ip", value).apply()

    var username: String
        get() = prefs.getString("user", "admin") ?: "admin"
        set(value) = prefs.edit().putString("user", value).apply()

    var password: String
        get() = prefs.getString("pass", "") ?: ""
        set(value) = prefs.edit().putString("pass", value).apply()
}

data class SignalStats(
    val rsrp: String = "--",
    val sinr: String = "--",
    val rsrq: String = "--",
    val activeBands: String = "--",
    val networkMode: String = "غير متصل"
)

class RouterWebBridge(
    private val webView: WebView,
    private val onSignalUpdated: (SignalStats) -> Unit,
    private val onStatusMessage: (String) -> Unit,
    private val onDebugLog: (String) -> Unit
) {

    @SuppressLint("SetJavaScriptEnabled")
    fun init(routerUrl: String) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
        }
        webView.addJavascriptInterface(this, "AndroidBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                onStatusMessage("تم تحميل صفحة الراوتر")
            }
        }
        webView.loadUrl(routerUrl)
    }

    fun login(user: String, pass: String) {
        val jsUser = JSONObject.quote(user)
        val jsPass = JSONObject.quote(pass)
        val js = """
            (function() {
                var u = document.querySelector('input[type="text"], input[name*="user"], #login-user');
                var p = document.querySelector('input[type="password"], #login-pass');
                var btn = document.querySelector('button[type="submit"], #login-btn, .btn-login, input[type="submit"]');
                if (u && p) {
                    u.value = $jsUser;
                    u.dispatchEvent(new Event('input', { bubbles: true }));
                    p.value = $jsPass;
                    p.dispatchEvent(new Event('input', { bubbles: true }));
                    if (btn) {
                        btn.click();
                        AndroidBridge.notifyStatus("جاري تسجيل الدخول...");
                    }
                } else {
                    AndroidBridge.notifyStatus("قد تكون مسجل الدخول بالفعل");
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun refreshSignal() {
        val js = """
            (function() {
                try {
                    if (typeof $ !== 'undefined' && $.xmo) {
                        $.xmo.getValuesTree("Device/Cellular", function(data) {
                            var str = JSON.stringify(data);
                            var rsrp = (str.match(/"RSRP":\s*"?(-?\d+)"?/) || [])[1] || "--";
                            var sinr = (str.match(/"SINR":\s*"?(-?\d+)"?/) || [])[1] || "--";
                            var rsrq = (str.match(/"RSRQ":\s*"?(-?\d+)"?/) || [])[1] || "--";
                            var band = (str.match(/"CurrentBand":\s*"([^"]+)"/) || [])[1] || "Auto";
                            var rat = (str.match(/"CurrentAccessTechnology":\s*"([^"]+)"/) || [])[1] || "5G/4G";
                            
                            AndroidBridge.updateSignal(
                                rsrp !== "--" ? rsrp + " dBm" : "--",
                                sinr !== "--" ? sinr + " dB" : "--",
                                rsrq !== "--" ? rsrq + " dB" : "--",
                                band,
                                rat
                            );
                        });
                    } else {
                        AndroidBridge.notifyStatus("يرجى تسجيل الدخول أولاً لقراءة الإشارة");
                    }
                } catch (e) {
                    AndroidBridge.notifyStatus("خطأ في قراءة الإشارة: " + e.message);
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun lockBands(lteBands: List<String>, nr5gBands: List<String>) {
        val lteStr = lteBands.joinToString(",")
        val nrStr = nr5gBands.joinToString(",")

        val js = """
            (function() {
                if (typeof $ !== 'undefined' && $.xmo) {
                    var paths = {};
                    if ('$lteStr' !== '') {
                        paths["Device/Cellular/Interfaces/Interface[1]/X_SAGEMCOM_LTEBandLock"] = '$lteStr';
                    }
                    if ('$nrStr' !== '') {
                        paths["Device/Cellular/Interfaces/Interface[1]/X_SAGEMCOM_NR5GBandLock"] = '$nrStr';
                    }
                    $.xmo.setValuesTree(paths, function() {
                        AndroidBridge.notifyStatus("تم تطبيق ودمج الترددات: " + '$lteStr' + " " + '$nrStr');
                    });
                } else {
                    AndroidBridge.notifyStatus("تأكد من تسجيل الدخول أولاً");
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun dumpCellularTree() {
        val js = """
            (function() {
                if (typeof $ !== 'undefined' && $.xmo) {
                    $.xmo.getValuesTree("Device/Cellular", function(data) {
                        AndroidBridge.receiveDebug(JSON.stringify(data, null, 2));
                    });
                } else {
                    AndroidBridge.receiveDebug("سجل الدخول أولاً لاستخراج مسارات الراوتر.");
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    @JavascriptInterface
    fun updateSignal(rsrp: String, sinr: String, rsrq: String, bands: String, mode: String) {
        webView.post {
            onSignalUpdated(SignalStats(rsrp, sinr, rsrq, bands, mode))
        }
    }

    @JavascriptInterface
    fun notifyStatus(msg: String) {
        webView.post {
            onStatusMessage(msg)
        }
    }

    @JavascriptInterface
    fun receiveDebug(log: String) {
        webView.post {
            onDebugLog(log)
        }
    }
}
