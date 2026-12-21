package com.example.batterylockpro

import android.content.Context
import android.util.Log

/** تم تعطيل الخط المضيء القديم بالكامل (بقى لا يرسم أي شيء فوق الشاشة). */
object ChargeLineOverlay {
    private const val TAG = "ChargeLineOverlay"

    fun show(context: Context) {
        // 👇 معطل بالكامل عشان ميرسمش المستطيل الأسود فوق البطارية
        Log.d(TAG, "show ignored (disabled)")
    }

    fun remove(context: Context) {
        // 👇 معطل: مفيش أي overlay اتضاف أصلاً
        Log.d(TAG, "remove ignored (disabled)")
    }
}