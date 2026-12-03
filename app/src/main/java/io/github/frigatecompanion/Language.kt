package io.github.frigatecompanion

import android.annotation.SuppressLint
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Idiomas com tradução no app. [tag] null = segue o idioma do sistema.
 * Os nomes ficam no próprio idioma (quem não lê português precisa achar "English").
 */
enum class AppLanguage(val tag: String?, val nativeName: String?) {
    SYSTEM(null, null),
    ENGLISH("en", "English"),
    SPANISH("es", "Español"),
    PORTUGUESE("pt-BR", "Português (Brasil)"),
}

/**
 * Idioma do app. No Android 13+ usa o idioma por app do sistema (também aparece em
 * Configurações > Apps > Idioma). Antes disso o app guarda a escolha e aplica nos contextos.
 * O contexto guardado é derivado do Application, que vive o processo todo: não vaza nada.
 */
@SuppressLint("StaticFieldLeak")
object Languages {
    private const val PREFS = "language"
    private const val KEY = "tag"

    @Volatile
    private var localized: Context? = null

    fun current(context: Context): AppLanguage = match(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
        } else {
            prefs(context).getString(KEY, null)
        },
    )

    /** "pt-PT", "pt-BR" -> português; "es-MX" -> espanhol; vazio -> sistema. */
    fun match(tags: String?): AppLanguage {
        val language = tags?.split(',')?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?.let { Locale.forLanguageTag(it).language } ?: return AppLanguage.SYSTEM
        return AppLanguage.entries.firstOrNull { it.tag != null && Locale.forLanguageTag(it.tag).language == language }
            ?: AppLanguage.SYSTEM
    }

    @SuppressLint("ApplySharedPref")
    fun set(activity: Activity, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // O sistema guarda a escolha e recria a activity sozinho.
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        } else {
            // commit (e não apply): a activity é recriada logo em seguida e precisa ler o novo valor.
            prefs(activity).edit().apply {
                if (language.tag == null) remove(KEY) else putString(KEY, language.tag)
            }.commit()
            localized = null
            if (language.tag == null) Locale.setDefault(Resources.getSystem().configuration.locales[0])
            activity.recreate()
        }
    }

    /** Android 12 ou anterior: contexto com o idioma escolhido (usado em attachBaseContext). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = prefs(base).getString(KEY, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
        return base.createConfigurationContext(config)
    }

    /** Recursos no idioma do app, para textos fora das telas (notificações, erros, serviço). */
    internal fun resources(): Resources {
        val app = CompanionApp.instance
        return (localized ?: wrap(app).also { localized = it }).resources
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Texto traduzido fora do Compose (nas telas, use `stringResource`). */
fun str(@StringRes id: Int, vararg args: Any): String = Languages.resources().getString(id, *args)

fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    Languages.resources().getQuantityString(id, count, *args)
