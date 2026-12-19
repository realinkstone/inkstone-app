package moe.boundless.kmp.reader.novel

import android.graphics.Typeface

/**
 * A typeface for a JVM test. The unit test android.jar has no real `Typeface` and its constructor is private, so one is allocated
 * without running it. Nothing in a test draws with it; it only has to be a non null value a style can hold.
 */
internal object TestFaces {
    val typeface: Typeface by lazy {
        val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Typeface::class.java) as Typeface
    }
}
