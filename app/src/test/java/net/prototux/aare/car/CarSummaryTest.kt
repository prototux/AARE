package net.prototux.aare.car

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.media.sink.MediaSinkServiceOuterClass.MediaSinkService
import aap_protobuf.service.navigationstatus.NavigationStatusServiceOuterClass.NavigationStatusService
import aap_protobuf.service.sensorsource.SensorSourceServiceOuterClass.SensorSourceService
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import org.junit.Assert.assertEquals
import org.junit.Test

/** The connection log's line about the car: who it is, what services and sensors it offers. */
class CarSummaryTest {
    private val response = ServiceDiscoveryResponse.newBuilder()
        .addChannels(Service.newBuilder().setId(2).setMediaSinkService(MediaSinkService.getDefaultInstance()))
        .addChannels(Service.newBuilder().setId(7).setNavigationStatusService(NavigationStatusService.getDefaultInstance()))
        .addChannels(Service.newBuilder().setId(8).setSensorSourceService(SensorSourceService.getDefaultInstance()))
        .build()

    @Test fun namesTheCarItsServicesAndSensorsInOrder() {
        val line = CarData.summary(response, CarData.Identity("Mazda", "CX-9", 2021),
            setOf(SensorType.SENSOR_SPEED, SensorType.SENSOR_LOCATION))
        assertEquals("car: Mazda CX-9 2021; services: media sink#2, navigation status#7, sensors#8; sensors: LOCATION, SPEED", line)
    }

    @Test fun noYearAndNoSensors() {
        val line = CarData.summary(ServiceDiscoveryResponse.getDefaultInstance(), CarData.Identity("Google", "Desktop Head Unit", null), emptySet())
        assertEquals("car: Google Desktop Head Unit; services: ; sensors: none", line)
    }

    @Test fun noIdentityOrABlankMake() {
        assertEquals("car: unknown; services: ; sensors: none", CarData.summary(ServiceDiscoveryResponse.getDefaultInstance(), null, emptySet()))
        assertEquals("car: CX-9; services: ; sensors: none",
            CarData.summary(ServiceDiscoveryResponse.getDefaultInstance(), CarData.Identity("", "CX-9", null), emptySet()))
    }
}
