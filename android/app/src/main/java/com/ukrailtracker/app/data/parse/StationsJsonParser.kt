package com.ukrailtracker.app.data.parse

import android.util.JsonReader
import android.util.JsonToken
import com.ukrailtracker.app.data.local.db.StationEntity
import com.ukrailtracker.app.data.source.SourcePayload
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStreamReader

data class StationWriteBatch(
    val stations: List<StationEntity>,
    val sourceVersion: Int = STATIONS_ASSET_VERSION,
)

/** Bump when the bundled asset format or content generation changes. */
const val STATIONS_ASSET_VERSION = 2

class StationsJsonParser {
    fun parse(payload: SourcePayload): StationWriteBatch {
        val stations = ArrayList<StationEntity>(3_000)
        JsonReader(InputStreamReader(ByteArrayInputStream(payload.bytes), Charsets.UTF_8)).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "stations" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            parseStation(reader)?.let(stations::add)
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        return StationWriteBatch(stations = stations)
    }

    /** Fields gathered while streaming one station object. */
    private class StationFields {
        var crs: String? = null
        var name: String? = null
        var lat: Double? = null
        var lng: Double? = null
        var operatorName = ""
        var operatorCode = ""
        var addressJson: String? = null
        var accessibilityJson: String? = null
        var stationMapUrl: String? = null
        var accessibleToilets: Boolean? = null
    }

    private fun parseStation(reader: JsonReader): StationEntity? {
        val fields = StationFields()
        readObject(reader) { key -> readStationField(reader, key, fields) }
        return toEntity(fields)
    }

    /** Reads the value for [key]; false when the key is not one we use (caller skips it). */
    private fun readStationField(reader: JsonReader, key: String, fields: StationFields): Boolean {
        when (key) {
            "crsCode" -> fields.crs = reader.nextString()
            "name" -> fields.name = reader.nextString()
            "location" -> readLocation(reader, fields)
            "stationOperator" -> readOperator(reader, fields)
            "address" -> if (!reader.consumeNull()) fields.addressJson = readFlatObjectAsJsonString(reader)
            "stationAccessibility" ->
                if (!reader.consumeNull()) fields.accessibilityJson = parseAccessibilitySummary(reader)
            "toiletsAndChanging" ->
                if (!reader.consumeNull()) fields.accessibleToilets = parseAccessibleToilets(reader)
            "stationMap" -> if (!reader.consumeNull()) fields.stationMapUrl = parseStationMapUrl(reader)
            else -> return false
        }
        return true
    }

    private fun readLocation(reader: JsonReader, fields: StationFields) {
        readObject(reader) { key ->
            when (key) {
                "latitude" -> fields.lat = reader.nextDouble()
                "longitude" -> fields.lng = reader.nextDouble()
                else -> return@readObject false
            }
            true
        }
    }

    private fun readOperator(reader: JsonReader, fields: StationFields) {
        readObjectOrNull(reader) { key ->
            when (key) {
                "name" -> fields.operatorName = reader.nextString()
                "operatorCode" -> fields.operatorCode = reader.nextString()
                else -> return@readObjectOrNull false
            }
            true
        }
    }

    private fun toEntity(fields: StationFields): StationEntity? {
        val crs = fields.crs
        val name = fields.name
        val lat = fields.lat
        val lng = fields.lng
        if (crs.isNullOrBlank() || name.isNullOrBlank() || lat == null || lng == null) return null

        val accessibleToilets = fields.accessibleToilets
        val accessibilityJson = if (accessibleToilets != null) {
            mergeAccessibleToilets(fields.accessibilityJson, accessibleToilets)
        } else {
            fields.accessibilityJson
        }
        return StationEntity(
            crsCode = crs,
            name = name,
            latitude = lat,
            longitude = lng,
            operatorName = fields.operatorName,
            operatorCode = fields.operatorCode,
            addressJson = fields.addressJson,
            accessibilityJson = accessibilityJson,
            stationMapUrl = fields.stationMapUrl,
        )
    }

    private fun parseAccessibilitySummary(reader: JsonReader): String {
        var stepFree: String? = null
        var rampAvailable: Boolean? = null
        var tactilePaving: String? = null
        var wheelchairsAvailable: Boolean? = null

        readObject(reader) { key ->
            when (key) {
                "stepFreeCategory" -> readObjectOrNull(reader) { inner ->
                    if (inner == "category") stepFree = readNullableString(reader)
                    inner == "category"
                }
                "trainRamp" -> readObjectOrNull(reader) { inner ->
                    if (inner == "available") rampAvailable = reader.nextBoolean()
                    inner == "available"
                }
                "tactilePaving" -> tactilePaving = readNullableString(reader)
                "wheelchairsAvailable" ->
                    if (!reader.consumeNull()) wheelchairsAvailable = reader.nextBoolean()
                else -> return@readObject false
            }
            true
        }

        val obj = JSONObject()
        stepFree?.let { obj.put("stepFree", it) }
        rampAvailable?.let { obj.put("rampAvailable", it) }
        tactilePaving?.let { obj.put("tactilePaving", it) }
        wheelchairsAvailable?.let { obj.put("wheelchairsAvailable", it) }
        return obj.toString()
    }

    private fun parseAccessibleToilets(reader: JsonReader): Boolean? {
        var result: Boolean? = null
        readObject(reader) { key ->
            if (key == "toilets") {
                readObjectOrNull(reader) { inner ->
                    if (inner == "accessibleToiletsAvailable" && !reader.consumeNull()) {
                        result = reader.nextBoolean()
                    }
                    inner == "accessibleToiletsAvailable"
                }
            }
            key == "toilets"
        }
        return result
    }

    /** Streams an object, calling [onField] per key; it returns false to have the value skipped. */
    private fun readObject(reader: JsonReader, onField: (String) -> Boolean) {
        reader.beginObject()
        while (reader.hasNext()) {
            if (!onField(reader.nextName())) reader.skipValue()
        }
        reader.endObject()
    }

    /** As [readObject], but a JSON null is consumed and nothing is read. */
    private fun readObjectOrNull(reader: JsonReader, onField: (String) -> Boolean) {
        if (!reader.consumeNull()) readObject(reader, onField)
    }

    /** Consumes a JSON null and returns true; false (nothing consumed) when the value is present. */
    private fun JsonReader.consumeNull(): Boolean {
        if (peek() != JsonToken.NULL) return false
        nextNull()
        return true
    }

    private fun parseStationMapUrl(reader: JsonReader): String? {
        var url: String? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "url" -> url = readNullableString(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return url?.takeIf { it.isNotBlank() }
    }

    private fun mergeAccessibleToilets(existing: String?, accessibleToilets: Boolean): String {
        val obj = existing?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        obj.put("accessibleToilets", accessibleToilets)
        return obj.toString()
    }

    private fun readFlatObjectAsJsonString(reader: JsonReader): String {
        val map = linkedMapOf<String, String?>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            when (reader.peek()) {
                JsonToken.NULL -> {
                    reader.nextNull()
                    map[key] = null
                }
                JsonToken.STRING -> map[key] = reader.nextString()
                JsonToken.NUMBER -> map[key] = reader.nextString()
                JsonToken.BOOLEAN -> map[key] = reader.nextBoolean().toString()
                else -> {
                    reader.skipValue()
                    map[key] = null
                }
            }
        }
        reader.endObject()
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v ?: JSONObject.NULL) }
        return obj.toString()
    }

    private fun readNullableString(reader: JsonReader): String? =
        when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.STRING -> reader.nextString()
            else -> {
                reader.skipValue()
                null
            }
        }
}
