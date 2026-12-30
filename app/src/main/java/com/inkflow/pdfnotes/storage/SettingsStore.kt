package com.inkflow.pdfnotes.storage

import android.content.Context
import com.inkflow.pdfnotes.model.DockEdge
import com.inkflow.pdfnotes.model.LayoutMode
import com.inkflow.pdfnotes.model.LibrarySortMode
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.PdfFilterMode
import com.inkflow.pdfnotes.model.StylusButtonAction

data class AppSettings(
    val darkMode: Boolean = false,
    val defaultTemplate: PaperTemplate = PaperTemplate.DOTTED,
    val defaultLayout: LayoutMode = LayoutMode.VERTICAL,
    val pdfFilterMode: PdfFilterMode = PdfFilterMode.NORMAL,
    val toolbarDockEdge: DockEdge = DockEdge.BOTTOM,
    val librarySortMode: LibrarySortMode = LibrarySortMode.RECENT,
    val customInkColors: List<Int> = emptyList(),
    val autoPalmRejection: Boolean = true,
    val stylusButtonAction: StylusButtonAction = StylusButtonAction.ERASER,
    /** Optional OEM keycode captured via Focus Pen Pro Gesture Binder (0 = default Android stylus keys). */
    val customStylusKeyCode: Int = 0,
    val showStylusHover: Boolean = true,
    val holdToSnapShapes: Boolean = true,
    val pressureSensitivity: Float = 1.0f,
    /** Handwriting stabilization [0.0 = raw, 0.75 = silky smooth]. */
    val stabilization: Float = 0.25f,
    val lockHorizontalDrift: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val autoHideTopBar: Boolean = false,
    val alwaysVectorInk: Boolean = true,
    val highDpiZoomPdf: Boolean = true
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("inkflow_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val rawCustom = prefs.getString("customInkColors", "").orEmpty()
        val parsedCustom = rawCustom.split(",").mapNotNull { it.trim().toIntOrNull() }.take(8)
        return AppSettings(
            darkMode = prefs.getBoolean("darkMode", false),
            defaultTemplate = runCatching {
                PaperTemplate.valueOf(prefs.getString("defaultTemplate", PaperTemplate.DOTTED.name)!!)
            }.getOrDefault(PaperTemplate.DOTTED),
            defaultLayout = runCatching {
                LayoutMode.valueOf(prefs.getString("defaultLayout", LayoutMode.VERTICAL.name)!!)
            }.getOrDefault(LayoutMode.VERTICAL),
            pdfFilterMode = runCatching {
                PdfFilterMode.valueOf(prefs.getString("pdfFilterMode", PdfFilterMode.NORMAL.name)!!)
            }.getOrDefault(PdfFilterMode.NORMAL),
            toolbarDockEdge = runCatching {
                DockEdge.valueOf(prefs.getString("toolbarDockEdge", DockEdge.BOTTOM.name)!!)
            }.getOrDefault(DockEdge.BOTTOM),
            librarySortMode = runCatching {
                LibrarySortMode.valueOf(prefs.getString("librarySortMode", LibrarySortMode.RECENT.name)!!)
            }.getOrDefault(LibrarySortMode.RECENT),
            customInkColors = parsedCustom,
            autoPalmRejection = prefs.getBoolean("autoPalmRejection", true),
            stylusButtonAction = runCatching {
                StylusButtonAction.valueOf(
                    prefs.getString("stylusButtonAction", StylusButtonAction.ERASER.name)!!
                )
            }.getOrDefault(StylusButtonAction.ERASER),
            customStylusKeyCode = prefs.getInt("customStylusKeyCode", 0),
            showStylusHover = prefs.getBoolean("showStylusHover", true),
            holdToSnapShapes = prefs.getBoolean("holdToSnapShapes", true),
            pressureSensitivity = prefs.getFloat("pressureSensitivity", 1.0f).coerceIn(0.6f, 1.6f),
            stabilization = prefs.getFloat("stabilization", 0.25f).coerceIn(0f, 0.75f),
            lockHorizontalDrift = prefs.getBoolean("lockHorizontalDrift", true),
            keepScreenAwake = prefs.getBoolean("keepScreenAwake", true),
            autoHideTopBar = prefs.getBoolean("autoHideTopBar", false),
            alwaysVectorInk = prefs.getBoolean("alwaysVectorInk", true),
            highDpiZoomPdf = prefs.getBoolean("highDpiZoomPdf", true)
        )
    }

    fun save(s: AppSettings) {
        prefs.edit()
            .putBoolean("darkMode", s.darkMode)
            .putString("defaultTemplate", s.defaultTemplate.name)
            .putString("defaultLayout", s.defaultLayout.name)
            .putString("pdfFilterMode", s.pdfFilterMode.name)
            .putString("toolbarDockEdge", s.toolbarDockEdge.name)
            .putString("librarySortMode", s.librarySortMode.name)
            .putString("customInkColors", s.customInkColors.take(8).joinToString(","))
            .putBoolean("autoPalmRejection", s.autoPalmRejection)
            .putString("stylusButtonAction", s.stylusButtonAction.name)
            .putInt("customStylusKeyCode", s.customStylusKeyCode)
            .putBoolean("showStylusHover", s.showStylusHover)
            .putBoolean("holdToSnapShapes", s.holdToSnapShapes)
            .putFloat("pressureSensitivity", s.pressureSensitivity)
            .putFloat("stabilization", s.stabilization)
            .putBoolean("lockHorizontalDrift", s.lockHorizontalDrift)
            .putBoolean("keepScreenAwake", s.keepScreenAwake)
            .putBoolean("autoHideTopBar", s.autoHideTopBar)
            .putBoolean("alwaysVectorInk", s.alwaysVectorInk)
            .putBoolean("highDpiZoomPdf", s.highDpiZoomPdf)
            .apply()
    }
}
