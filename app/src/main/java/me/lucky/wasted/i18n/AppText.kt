package me.lucky.wasted.i18n

import java.util.Locale

/**
 * Optional Android resource resolver installed by the Application process.
 * Pure JVM components keep their default English text when no resolver is installed.
 */
fun interface AppTextResolver {
    fun resolve(key: String, args: Array<out Any?>): String?
}

/**
 * Keyed UI text lookup for pure domain components that cannot depend on Android resources.
 * Keys map 1:1 to string resources named `key`; English defaults are generated in
 * [AppTextDefaults] for JVM tests and non-Android fallbacks.
 */
object AppText {
    @Volatile
    private var resolver: AppTextResolver? = null

    fun installResolver(resolver: AppTextResolver?) {
        this.resolver = resolver
    }

    fun text(key: String, vararg args: Any?): String {
        resolver?.resolve(key, args)?.let { return it }
        val template = AppTextDefaults.english[key] ?: return key
        if (args.isEmpty()) return template
        return try {
            String.format(Locale.US, template, *args)
        } catch (_: RuntimeException) {
            template
        }
    }
}
