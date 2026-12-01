package com.example.smartclock.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 공공데이터포털 "한국천문연구원_특일 정보" 공휴일 API (getRestDeInfo).
 * 대체공휴일·임시공휴일·선거일까지 포함된다. 활용신청 후 받은 서비스 키가 필요하다.
 */
object HolidayApi {
    private const val ENDPOINT =
        "https://apis.data.go.kr/B090041/openapi/service/SpcdeInfoService/getRestDeInfo"

    class ApiException(message: String) : Exception(message)

    /** 한 해의 공휴일을 받아 "yyyy-MM-dd" → 이름 맵으로 돌려준다. 네트워크 스레드에서 호출할 것. */
    fun fetchYear(serviceKey: String, year: Int): Map<String, String> {
        if (serviceKey.isBlank()) throw ApiException("서비스 키를 입력하세요")
        // 포털에서 주는 키는 인코딩된 것(Encoding)과 아닌 것(Decoding) 두 가지가 있다.
        val key = if (serviceKey.contains('%')) serviceKey else URLEncoder.encode(serviceKey, "UTF-8")
        val result = mutableMapOf<String, String>()
        for (month in 1..12) {
            val url = "$ENDPOINT?serviceKey=$key&solYear=$year&solMonth=%02d&numOfRows=50&_type=json".format(month)
            val body = get(url)
            parse(body, result)
        }
        return result
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiException("서버 오류 ($code)")
            return text
        } finally {
            conn.disconnect()
        }
    }

    internal fun parse(body: String, out: MutableMap<String, String>) {
        val trimmed = body.trim()
        if (!trimmed.startsWith("{")) {
            // 키 오류 등은 XML로 온다
            val msg = Regex("<returnAuthMsg>(.*?)</returnAuthMsg>").find(trimmed)?.groupValues?.get(1)
                ?: Regex("<resultMsg>(.*?)</resultMsg>").find(trimmed)?.groupValues?.get(1)
                ?: "알 수 없는 응답"
            throw ApiException(
                if (msg.contains("SERVICE_KEY") || msg.contains("KEY")) "서비스 키가 올바르지 않거나 아직 승인되지 않았어요 ($msg)" else msg
            )
        }
        val response = JSONObject(trimmed).getJSONObject("response")
        val header = response.optJSONObject("header")
        val resultCode = header?.optString("resultCode") ?: "00"
        if (resultCode != "00") throw ApiException(header?.optString("resultMsg") ?: "오류 $resultCode")
        val items = response.optJSONObject("body")?.opt("items") as? JSONObject ?: return // 빈 달은 "" 로 온다
        val arr = when (val item = items.opt("item")) {
            is JSONArray -> item
            is JSONObject -> JSONArray().put(item)
            else -> return
        }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("isHoliday") != "Y") continue
            val d = o.get("locdate").toString() // 20260101
            if (d.length != 8) continue
            val key = "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)}"
            val name = o.optString("dateName")
            out[key] = out[key]?.let { if (it.contains(name)) it else "$it·$name" } ?: name
        }
    }
}
