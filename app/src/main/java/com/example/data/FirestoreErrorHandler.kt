package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()

    val providerDataArray = JSONArray()
    currentUser?.providerData?.forEach { profile ->
        providerDataArray.put(
            JSONObject().apply {
                put("providerId", profile.providerId)
                put("displayName", profile.displayName ?: JSONObject.NULL)
                put("email", profile.email ?: JSONObject.NULL)
                put("photoUrl", profile.photoUrl?.toString() ?: JSONObject.NULL)
            }
        )
    }

    val errInfo = JSONObject().apply {
        put("error", exception.message ?: exception.toString())
        put("operationType", operationType.value)
        put("path", path ?: JSONObject.NULL)
        put(
            "authInfo",
            JSONObject().apply {
                put("userId", currentUser?.uid ?: JSONObject.NULL)
                put("email", currentUser?.email ?: JSONObject.NULL)
                put("emailVerified", currentUser?.isEmailVerified ?: false)
                put("isAnonymous", currentUser?.isAnonymous ?: false)
                put("tenantId", currentUser?.tenantId ?: JSONObject.NULL)
                put("providerInfo", providerDataArray)
            }
        )
    }

    Log.e("FirestoreError", errInfo.toString(), exception)

    val fsEx = exception as? FirebaseFirestoreException
    return when (fsEx?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "لا توجد صلاحية للوصول إلى هذه البيانات."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "يرجى تسجيل الدخول للمزامنة السحابية."
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
            "الاتصال بالسحابة ضعيف الآن — يتم الحفظ محلياً تلقائياً."
        else -> "تعذرت المزامنة السحابية حالياً."
    }
}
