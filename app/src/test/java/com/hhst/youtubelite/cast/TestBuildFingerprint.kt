package com.hhst.youtubelite.cast

import android.os.Build

/**
 * Media3 1.11 reads Build.FINGERPRINT the first time ParsableByteArray checks its bounds, and the
 * plain JVM android.jar leaves it null, which throws. Tests that parse media bytes call this first.
 */
internal object TestBuildFingerprint {
    fun ensure() {
        if (Build.FINGERPRINT != null) return
        val field = Build::class.java.getField("FINGERPRINT")
        val unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null) as sun.misc.Unsafe
        @Suppress("DEPRECATION")
        unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), "jvm-unit-test")
    }
}
