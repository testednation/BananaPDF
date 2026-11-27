package com.example.engine

import com.example.model.AppStartupDestination
import com.example.model.AppStartupPreferences
import com.example.model.FavoriteDocumentConfig
import com.example.model.FavoriteOpenAction
import com.example.model.NUpConfig
import com.example.model.NUpFlowOrder
import com.example.model.NUpMode
import com.example.model.NUpOrientation
import com.example.model.NUpPageSize
import com.example.model.PhotoScaleMode
import com.example.model.SavedQuickActionType
import com.example.model.SavedRepeatableAction
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure JSON codec for persisting [SavedRepeatableAction] records and [NUpConfig]
 * presets inside Jetpack DataStore preferences.
 */
object StudioActionsCodec {

    fun encodeActions(actions: List<SavedRepeatableAction>): String {
        val arr = JSONArray()
        for (item in actions) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("actionType", item.actionType.name)
                if (item.compressionPresetName != null) {
                    put("compressionPresetName", item.compressionPresetName)
                }
                if (item.savedPhotoPath != null) {
                    put("savedPhotoPath", item.savedPhotoPath)
                }
                put("createdAtMillis", item.createdAtMillis)
                put("lastUsedMillis", item.lastUsedMillis)
                put("runCount", item.runCount)
                item.nupConfig?.let { cfg ->
                    put("nupConfig", encodeNUpConfig(cfg))
                }
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeActions(rawJson: String?): List<SavedRepeatableAction> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val typeName = obj.optString("actionType")
                    val type = SavedQuickActionType.entries.firstOrNull { it.name == typeName }
                        ?: continue
                    val nupObj = obj.optJSONObject("nupConfig")
                    add(
                        SavedRepeatableAction(
                            id = id,
                            name = name,
                            actionType = type,
                            nupConfig = nupObj?.let(::decodeNUpConfig),
                            compressionPresetName = obj.optString("compressionPresetName").takeIf { it.isNotBlank() },
                            savedPhotoPath = obj.optString("savedPhotoPath").takeIf { it.isNotBlank() },
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            lastUsedMillis = obj.optLong("lastUsedMillis", 0L),
                            runCount = obj.optInt("runCount", 0)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeNUpConfig(cfg: NUpConfig): JSONObject = JSONObject().apply {
        put("mode", cfg.mode.name)
        put("columns", cfg.columns)
        put("rows", cfg.rows)
        put("pageSize", cfg.pageSize.name)
        put("orientation", cfg.orientation.name)
        put("marginPt", cfg.marginPt.toDouble())
        put("gutterPt", cfg.gutterPt.toDouble())
        put("drawCellBorders", cfg.drawCellBorders)
        put("drawCutMarks", cfg.drawCutMarks)
        put("flowOrder", cfg.flowOrder.name)
        put("repeatSinglePdfPage", cfg.repeatSinglePdfPage)
        put("photoScaleMode", cfg.photoScaleMode.name)
        put("photoRotationDegrees", cfg.photoRotationDegrees)
        put("repeatCount", cfg.repeatCount)
    }

    fun decodeNUpConfig(obj: JSONObject): NUpConfig {
        val mode = NUpMode.entries.firstOrNull { it.name == obj.optString("mode") }
            ?: NUpMode.PDF_PAGES_NUP
        val pageSize = NUpPageSize.entries.firstOrNull { it.name == obj.optString("pageSize") }
            ?: NUpPageSize.LETTER
        val orientation = NUpOrientation.entries.firstOrNull { it.name == obj.optString("orientation") }
            ?: NUpOrientation.PORTRAIT
        val flowOrder = NUpFlowOrder.entries.firstOrNull { it.name == obj.optString("flowOrder") }
            ?: NUpFlowOrder.ROW_MAJOR
        val scaleMode = PhotoScaleMode.entries.firstOrNull { it.name == obj.optString("photoScaleMode") }
            ?: PhotoScaleMode.FIT

        return NUpConfig(
            mode = mode,
            columns = obj.optInt("columns", 2).coerceIn(1, 6),
            rows = obj.optInt("rows", 2).coerceIn(1, 8),
            pageSize = pageSize,
            orientation = orientation,
            marginPt = obj.optDouble("marginPt", 24.0).toFloat().coerceIn(0f, 72f),
            gutterPt = obj.optDouble("gutterPt", 12.0).toFloat().coerceIn(0f, 48f),
            drawCellBorders = obj.optBoolean("drawCellBorders", true),
            drawCutMarks = obj.optBoolean("drawCutMarks", false),
            flowOrder = flowOrder,
            repeatSinglePdfPage = obj.optBoolean("repeatSinglePdfPage", false),
            photoScaleMode = scaleMode,
            photoRotationDegrees = obj.optInt("photoRotationDegrees", 0),
            repeatCount = obj.optInt("repeatCount", 0).coerceAtLeast(0)
        )
    }

    fun parseStartupPreferences(
        destinationKey: String?,
        targetDocId: String?,
        startPageNumber: Int?
    ): AppStartupPreferences {
        return AppStartupPreferences(
            destination = AppStartupDestination.fromKey(destinationKey),
            targetDocumentId = targetDocId?.takeIf { it.isNotBlank() },
            startPdfPageNumber = (startPageNumber ?: 1).coerceAtLeast(0)
        )
    }

    fun encodeFavoriteConfigs(configs: Map<String, FavoriteDocumentConfig>): String {
        val arr = JSONArray()
        for (cfg in configs.values) {
            val obj = JSONObject().apply {
                put("docId", cfg.docId)
                put("openPageNumber", cfg.openPageNumber)
                put("defaultAction", cfg.defaultAction.name)
                put("printOnlyPinnedPage", cfg.printOnlyPinnedPage)
                put("pinnedAtMillis", cfg.pinnedAtMillis)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeFavoriteConfigs(rawJson: String?): Map<String, FavoriteDocumentConfig> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildMap(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val docId = obj.optString("docId").takeIf { it.isNotBlank() } ?: continue
                    val action = FavoriteOpenAction.entries.firstOrNull {
                        it.name == obj.optString("defaultAction")
                    } ?: FavoriteOpenAction.OPEN_READER
                    put(
                        docId,
                        FavoriteDocumentConfig(
                            docId = docId,
                            openPageNumber = obj.optInt("openPageNumber", 1).coerceAtLeast(0),
                            defaultAction = action,
                            printOnlyPinnedPage = obj.optBoolean("printOnlyPinnedPage", false),
                            pinnedAtMillis = obj.optLong("pinnedAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }
}
