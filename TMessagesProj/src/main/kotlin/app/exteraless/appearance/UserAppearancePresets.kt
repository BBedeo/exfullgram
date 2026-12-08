package app.exteraless.appearance

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import app.exteraless.chats.ChatsConfig
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.LiteMode
import org.telegram.ui.LaunchActivity
import org.telegram.ui.MainTabsLayout
import tw.nekomimi.nekogram.NekoConfig
import tw.nekomimi.nekogram.config.ConfigItem
import tw.nekomimi.nekogram.utils.ShareUtil
import xyz.nextalone.nagram.NaConfig
import java.io.File

/**
 * Пресеты оформления, сохранённые пользователем.
 *
 * Хранятся в своём файле SharedPreferences, а не в `nkmrcfg`: профили аккаунтов подменяют
 * `nkmrcfg`, а пресеты общие для всех аккаунтов. Данные приложения переживают обновление поверх,
 * поэтому файл никогда не чистится при смене версии.
 *
 * Пресет — снимок всех настроек экрана «Оформление»: [AppearanceConfig] целиком, внешние
 * настройки, которые правят экран и встроенные [AppearancePresets], и три псевдоключа.
 * При применении неизвестный ключ и значение не того типа пропускаются, поэтому пресет из
 * старой версии не ломает новую.
 */
object UserAppearancePresets {

    const val PREFS_FILE = "exfullgram_appearance_user_presets"
    private const val KEY_PRESETS = "presets"
    private const val KEY_PRESETS_BROKEN = "presets_unreadable_backup"
    const val FILE_FORMAT = "exfullgram-appearance-preset"
    private const val FILE_VERSION = 1
    private const val MAX_NAME_LENGTH = 64
    private const val MAX_FILE_BYTES = 256 * 1024

    private const val KEY_BOTTOM_NAVIGATION = "_bottomNavigationMode"
    private const val KEY_LITE_LIQUID_GLASS = "_liteLiquidGlass"
    private const val KEY_LITE_CHAT_BLUR = "_liteChatBlur"

    class UserPreset(val name: String, val values: JSONObject)

    private fun prefs(): SharedPreferences =
        ApplicationLoader.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    /**
     * Всё, что входит в снимок. setConfig* только сохраняет значение, поэтому порядок не важен:
     * зависимые экраны пересобираются после [AppearancePresets.refreshAppearance].
     * Сопоставление с текущими настройками смотрит только сохранённые ключи: старый пресет
     * не знает о новых настройках и не мешает им.
     */
    private fun items(): List<ConfigItem> {
        AppearanceConfig.ensureLoaded()
        ChatsConfig.ensureLoaded()
        val list = ArrayList<ConfigItem>(AppearanceConfig.items())
        list += listOf(
            NaConfig.switchStyle, NaConfig.sliderStyle, NaConfig.disableAvatarBlur,
            NaConfig.hideDividers, NaConfig.chatDecoration, NaConfig.backAnimationStyle,
            NaConfig.centerActionBarTitle, NaConfig.centerActionBarTitleType,
            NaConfig.ignoreUnreadCount, NaConfig.customTitle,
            NekoConfig.tabsTitleType, NekoConfig.actionBarDecoration, NekoConfig.typeface,
            NekoConfig.useSystemEmoji, NekoConfig.hideAllTab,
            ChatsConfig.dismissMenuOnDragOut
        )
        return list.filter { isSupported(it.type) && it.key !in EXCLUDED_KEYS }
    }

    /** Служебные флаги миграций и ссылка на локальный файл шрифта: не часть внешнего вида. */
    private val EXCLUDED_KEYS = setOf(
        "OEAppearanceTitleTextMigrated",
        "OEAppearanceM3PresetSyncV2",
        "OEAppearanceCustomFont"
    )

    private fun isSupported(type: Int): Boolean = type == ConfigItem.configTypeBool ||
        type == ConfigItem.configTypeInt || type == ConfigItem.configTypeLong ||
        type == ConfigItem.configTypeFloat || type == ConfigItem.configTypeString

    /** Значение из JSON в типе настройки или null, если тип не совпал. */
    private fun typed(type: Int, raw: Any?): Any? = when (type) {
        ConfigItem.configTypeBool -> raw as? Boolean
        ConfigItem.configTypeInt -> (raw as? Number)?.takeIf { raw !is Double && raw !is Float }?.toLong()
            ?.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()
        ConfigItem.configTypeLong -> (raw as? Number)?.takeIf { raw !is Double && raw !is Float }?.toLong()
        // NaN и бесконечность JSONObject.put не примет: снимок упал бы на каждом открытии экрана.
        ConfigItem.configTypeFloat -> (raw as? Number)?.toFloat()?.takeIf { it.isFinite() }
        ConfigItem.configTypeString -> raw as? String
        else -> null
    }

    private fun snapshot(): JSONObject {
        val values = JSONObject()
        for (item in items()) {
            val value = item.value
            if (value is Float && !value.isFinite()) continue
            values.put(item.key, value)
        }
        values.put(KEY_BOTTOM_NAVIGATION, MainTabsLayout.getBottomNavigationMode())
        values.put(KEY_LITE_LIQUID_GLASS, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS))
        values.put(KEY_LITE_CHAT_BLUR, LiteMode.isEnabled(LiteMode.FLAG_CHAT_BLUR))
        return values
    }

    /** Оставить только известные ключи с подходящим типом: граница доверия для импорта. */
    private fun sanitize(values: JSONObject): JSONObject {
        val known = items().associateBy { it.key }
        val clean = JSONObject()
        val keys = values.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val raw = values.opt(key)
            val ok = when (key) {
                KEY_BOTTOM_NAVIGATION -> raw is Int
                KEY_LITE_LIQUID_GLASS, KEY_LITE_CHAT_BLUR -> raw is Boolean
                else -> known[key]?.let { typed(it.type, raw) != null } ?: false
            }
            if (ok) clean.put(key, raw)
        }
        return clean
    }

    @JvmStatic
    fun list(): List<UserPreset> {
        val text = prefs().getString(KEY_PRESETS, null) ?: return emptyList()
        return try {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val name = obj.optString("name").trim()
                val values = obj.optJSONObject("values")
                if (name.isEmpty() || values == null) null else UserPreset(name, values)
            }
        } catch (e: Exception) {
            FileLog.e(e)
            // Следующий store() перезапишет ключ: сначала сохранить нечитаемый список, чтобы не потерять его.
            if (!prefs().contains(KEY_PRESETS_BROKEN)) {
                prefs().edit().putString(KEY_PRESETS_BROKEN, text).apply()
            }
            emptyList()
        }
    }

    private fun store(presets: List<UserPreset>) {
        val array = JSONArray()
        for (preset in presets) {
            array.put(JSONObject().put("name", preset.name).put("values", preset.values))
        }
        prefs().edit().putString(KEY_PRESETS, array.toString()).apply()
    }

    private fun cleanName(name: String): String = name.trim().take(MAX_NAME_LENGTH)

    /** [base], а если такое имя занято — «base (2)», «base (3)»… */
    @JvmStatic
    fun uniqueName(base: String): String {
        val taken = list().map { it.name }.toSet()
        val clean = cleanName(base)
        if (clean !in taken) return clean
        var n = 2
        while ("$clean ($n)" in taken) n++
        return "$clean ($n)"
    }

    /** Сохранить текущие настройки новым пресетом. Пустое имя — null. */
    @JvmStatic
    fun saveCurrent(name: String): UserPreset? {
        if (cleanName(name).isEmpty()) return null
        val preset = UserPreset(uniqueName(name), snapshot())
        store(list() + preset)
        return preset
    }

    @JvmStatic
    fun rename(oldName: String, newName: String): String? {
        if (cleanName(newName).isEmpty()) return null
        val presets = list()
        val index = presets.indexOfFirst { it.name == oldName }
        if (index < 0) return null
        if (cleanName(newName) == oldName) return oldName
        val finalName = uniqueName(newName)
        store(presets.toMutableList().also { it[index] = UserPreset(finalName, presets[index].values) })
        return finalName
    }

    @JvmStatic
    fun delete(name: String) {
        store(list().filter { it.name != name })
    }

    @JvmStatic
    fun find(name: String): UserPreset? = list().firstOrNull { it.name == name }

    @JvmStatic
    fun apply(preset: UserPreset, activity: Activity?): Boolean {
        val values = preset.values
        for (item in items()) {
            if (!values.has(item.key)) continue
            val value = typed(item.type, values.opt(item.key)) ?: continue
            when (item.type) {
                ConfigItem.configTypeBool -> item.setConfigBool(value as Boolean)
                ConfigItem.configTypeInt -> item.setConfigInt(value as Int)
                ConfigItem.configTypeLong -> item.setConfigLong(value as Long)
                ConfigItem.configTypeFloat -> item.setConfigFloat(value as Float)
                ConfigItem.configTypeString -> item.setConfigString(value as String)
            }
        }
        (values.opt(KEY_BOTTOM_NAVIGATION) as? Int)?.let { MainTabsLayout.setBottomNavigationMode(it) }
        (values.opt(KEY_LITE_LIQUID_GLASS) as? Boolean)?.let { LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, it) }
        (values.opt(KEY_LITE_CHAT_BLUR) as? Boolean)?.let { LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, it) }
        if (activity is LaunchActivity) {
            activity.syncDrawerContainerEnabled()
        }
        AppearancePresets.refreshAppearance()
        return true
    }

    /** Имя своего пресета, с которым совпадают текущие настройки, иначе null. */
    @JvmStatic
    fun currentName(): String? {
        val presets = list()
        if (presets.isEmpty()) return null
        val current = snapshot()
        val types = items().associate { it.key to it.type }
        return presets.firstOrNull { preset -> matches(preset.values, current, types) }?.name
    }

    private fun matches(saved: JSONObject, current: JSONObject, types: Map<String, Int>): Boolean {
        val keys = saved.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!current.has(key)) continue
            val type = types[key]
            val same = if (type == null) {
                saved.opt(key) == current.opt(key)
            } else {
                typed(type, saved.opt(key)) == typed(type, current.opt(key))
            }
            if (!same) return false
        }
        return true
    }

    // ---- Файл ----

    @JvmStatic
    fun toFileJson(preset: UserPreset): String = JSONObject()
        .put("format", FILE_FORMAT)
        .put("version", FILE_VERSION)
        .put("name", preset.name)
        .put("values", preset.values)
        .toString(2)

    /** Разобрать файл пресета. Чужой формат или пустой набор значений — null. */
    @JvmStatic
    fun fromFileJson(text: String): UserPreset? = try {
        val obj = JSONObject(text)
        if (obj.optString("format") != FILE_FORMAT) {
            null
        } else {
            val values = sanitize(obj.optJSONObject("values") ?: JSONObject())
            val name = cleanName(obj.optString("name")).ifEmpty { "Preset" }
            if (values.length() == 0) null else UserPreset(name, values)
        }
    } catch (e: Exception) {
        null
    }

    /** Добавить разобранный из файла пресет; имя делается уникальным. */
    @JvmStatic
    fun addImported(preset: UserPreset): UserPreset {
        val added = UserPreset(uniqueName(preset.name), preset.values)
        store(list() + added)
        return added
    }

    /** Прочитать файл пресета по Uri из системного выбора файла. */
    @JvmStatic
    fun readImport(context: Context, uri: android.net.Uri): UserPreset? = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            // Читать не больше лимита + 1 байт: огромный файл не должен выбить OutOfMemoryError.
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (total <= MAX_FILE_BYTES) {
                val n = stream.read(chunk)
                if (n < 0) break
                buffer.write(chunk, 0, n)
                total += n
            }
            if (total > MAX_FILE_BYTES) null else fromFileJson(buffer.toString("UTF-8"))
        }
    } catch (e: Exception) {
        FileLog.e(e)
        null
    }

    @JvmStatic
    fun share(context: Context, preset: UserPreset) {
        try {
            val safe = preset.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").trim().ifEmpty { "preset" }
            val dir = File(AndroidUtilities.getCacheDir(), "appearance_presets").apply { mkdirs() }
            val file = File(dir, "$safe.exfullgram-preset.json")
            file.writeText(toFileJson(preset), Charsets.UTF_8)
            ShareUtil.shareFile(context, file)
        } catch (e: Exception) {
            FileLog.e(e)
        }
    }
}
