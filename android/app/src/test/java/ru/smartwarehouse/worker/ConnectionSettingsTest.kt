package ru.smartwarehouse.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionSettingsTest {
    @Test
    fun acceptsBaseAddressAndTasksLink() {
        val base = "http://server:8080/wms/hs/api"
        for (address in listOf(base, "$base/", "$base/tasks", " $base/tasks/ ")) {
            assertEquals(base, normalizeApiUrl(address))
        }
    }

    @Test
    fun preservesEscapedPublicationPath() {
        assertEquals(
            "https://server/my%20warehouse/hs/api",
            normalizeApiUrl("https://server/my%20warehouse/hs/api/tasks"),
        )
    }

    @Test
    fun rejectsInvalidConnectionAddresses() {
        val invalidAddresses = listOf(
            "",
            "server:8080/wms/hs/api",
            "ftp://server/wms/hs/api",
            "http://server:8080:8080/wms/hs/api",
            "http://server:65536/wms/hs/api",
            "http://server:/wms/hs/api",
            "http://user:password@server/wms/hs/api",
            "https://server/wms/hs/api?x=1",
            "https://server/wms/hs/api#tasks",
        )
        for (address in invalidAddresses) {
            assertNull(address, normalizeApiUrl(address))
        }
    }
}
