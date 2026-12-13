package com.ukrailtracker.localtimetable.data.mapper

import com.ukrailtracker.localtimetable.data.local.db.StationEntity
import com.ukrailtracker.localtimetable.domain.model.StationAccessibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StationMappersTest {

    private fun entity(
        crs: String = "BHM",
        name: String = "Birmingham New Street",
        addressJson: String? = null,
        accessibilityJson: String? = null,
    ) = StationEntity(
        crsCode = crs,
        name = name,
        latitude = 52.4778,
        longitude = -1.8996,
        operatorName = "West Midlands Railway",
        operatorCode = "LM",
        addressJson = addressJson,
        accessibilityJson = accessibilityJson,
    )

    // -------------------------------------------------------------------------
    // Characterisation of the mapper as it was before the name trim (green on unchanged code).
    // -------------------------------------------------------------------------

    @Test
    fun readsAddressLinesAndPostcodeFromAddressJson() {
        val station = entity(
            addressJson = """{"addressLine1":"Station Street","addressLine2":"  Birmingham ","addressLine3":"null","addressLine4":"","postcode":"B2 4QA"}""",
        ).toDomain()

        assertEquals(listOf("Station Street", "Birmingham"), station.addressLines)
        assertEquals("B2 4QA", station.postcode)
    }

    @Test
    fun readsAccessibilityFieldsFromAccessibilityJson() {
        val station = entity(
            accessibilityJson = """{"stepFree":"full","rampAvailable":true,"tactilePaving":"yes","wheelchairsAvailable":false,"accessibleToilets":true}""",
        ).toDomain()

        assertEquals("full", station.accessibility.stepFreeCategory)
        assertEquals(true, station.accessibility.rampAvailable)
        assertEquals("yes", station.accessibility.tactilePaving)
        assertEquals(false, station.accessibility.wheelchairsAvailable)
        assertEquals(true, station.accessibility.accessibleToiletsAvailable)
    }

    @Test
    fun aMissingAddressAndMissingAccessibilityGiveEmptyDefaults() {
        val station = entity(addressJson = null, accessibilityJson = null).toDomain()

        assertEquals(emptyList<String>(), station.addressLines)
        assertNull(station.postcode)
        assertEquals(StationAccessibility(), station.accessibility)
    }

    // -------------------------------------------------------------------------
    // The name trim (AC5.5.1): leading and trailing spaces only.
    // -------------------------------------------------------------------------

    @Test
    fun theSixTrailingSpaceNamesComeOutTrimmed() {
        val raw = listOf(
            "East Croydon ",
            "Highbury & Islington ",
            "Motherwell ",
            "Scunthorpe ",
            "St Neots ",
            "Yatton ",
        )
        val mapped = raw.map { entity(name = it).toDomain().name }

        assertEquals(
            listOf("East Croydon", "Highbury & Islington", "Motherwell", "Scunthorpe", "St Neots", "Yatton"),
            mapped,
        )
    }

    @Test
    fun internalDoubleSpacesAreKept() {
        assertEquals("Kings  Norton", entity(name = " Kings  Norton ").toDomain().name)
    }

    @Test
    fun mappedStationsSortByNameInTheRightOrder() {
        val mapped = listOf("Yatton ", "St Neots ", "Birmingham New Street", "East Croydon ", "Motherwell ")
            .mapIndexed { i, n -> entity(crs = "T0$i", name = n).toDomain() }

        assertEquals(
            listOf("Birmingham New Street", "East Croydon", "Motherwell", "St Neots", "Yatton"),
            mapped.sortedBy { it.name }.map { it.name },
        )
    }

    @Test
    fun aSearchForMotherwellMatchesTheMappedName() {
        val mapped = listOf("Motherwell ", "Wolverhampton").mapIndexed { i, n -> entity(crs = "T0$i", name = n).toDomain() }

        assertEquals(listOf("Motherwell"), mapped.filter { it.name == "Motherwell" }.map { it.name })
        assertEquals(listOf("Motherwell"), mapped.filter { it.name.startsWith("Motherwell") }.map { it.name })
    }

    @Test
    fun anAlreadyTrimmedNameIsUnchanged() {
        assertEquals("Birmingham New Street", entity(name = "Birmingham New Street").toDomain().name)
    }
}
