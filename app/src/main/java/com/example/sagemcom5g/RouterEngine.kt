package com.example.sagemcom5g

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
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
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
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
        val lteJson = JSONArray(lteBands).toString()
        val nrJson = JSONArray(nr5gBands).toString()

        val js = """
            (function() {
                if (typeof $ !== 'undefined' && $.xmo) {
                    var lte = $lteJson;
                    var nr = $nrJson;
                    var lteValue = lte.join(",");
                    var nrValue = nr.join(",");
                    $.xmo.getValuesTree("Device/Cellular", function(data) {
                        var paths = {};
                        var lteKey = null;
                        var nrKey = null;
                        var scan = function(value, path) {
                            if (!value || typeof value !== "object") return;
                            Object.keys(value).forEach(function(key) {
                                var child = value[key];
                                var lower = key.toLowerCase();
                                var fullPath = path ? path + "/" + key : key;
                                if (lower.indexOf("lte") >= 0 && lower.indexOf("band") >= 0 &&
                                    (lower.indexOf("lock") >= 0 || lower.indexOf("select") >= 0)) {
                                    lteKey = lteKey || fullPath;
                                }
                                if ((lower.indexOf("nr") >= 0 || lower.indexOf("5g") >= 0) &&
                                    lower.indexOf("band") >= 0 &&
                                    (lower.indexOf("lock") >= 0 || lower.indexOf("select") >= 0)) {
                                    nrKey = nrKey || fullPath;
                                }
                                scan(child, fullPath);
                            });
                        };
                        scan(data, "");
                        if (lteKey) paths[lteKey] = lteValue;
                        if (nrKey) paths[nrKey] = nrValue;
                        if (!lteKey && !nrKey) {
                            var candidates = [
                                "Device/Cellular/Interfaces/Interface[1]/X_SAGEMCOM_LTEBandLock",
                                "Device/Cellular/Interfaces/Interface[1]/X_SAGEMCOM_NR5GBandLock"
                            ];
                            if (lte.length) paths[candidates[0]] = lteValue;
                            if (nr.length) paths[candidates[1]] = nrValue;
                        }
                        if (Object.keys(paths).length === 0) {
                            AndroidBridge.notifyStatus("لم يتم العثور على مسارات تثبيت الترددات لهذا الإصدار");
                            return;
                        }
                        $.xmo.setValuesTree(paths, function() {
                            if (lte.length === 0 && nr.length === 0) {
                                AndroidBridge.notifyStatus("تمت إعادة الترددات إلى الوضع التلقائي");
                            } else {
                                AndroidBridge.notifyStatus("تم إرسال قفل الترددات إلى الراوتر");
                            }
                        });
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
