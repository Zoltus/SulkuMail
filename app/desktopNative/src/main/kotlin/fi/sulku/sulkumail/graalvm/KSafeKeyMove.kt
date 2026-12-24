package fi.sulku.sulkumail.graalvm

import com.oracle.svm.core.annotate.Substitute
import com.oracle.svm.core.annotate.TargetClass

/**
 * GraalVM 25.6 crashes while compiling this function of KSafe, so the GraalVM build leaves it out. It moves all keys
 * from KSafe's old storage at start, which isn't needed: KSafe also moves each key when it's used.
 */
@Suppress("unused", "UNUSED_PARAMETER")
@TargetClass(className = $$"eu.anifantakis.lib.ksafe.internal.JvmSoftwareEncryption$migrateLegacyKeysSuspend$2")
internal class KSafeKeyMove {
    @Substitute
    fun invokeSuspend(result: Any?): Any? = Unit
}
