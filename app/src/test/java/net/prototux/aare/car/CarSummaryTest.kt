package net.prototux.aare.car

import net.prototux.aare.link.CarAbout
import net.prototux.aare.link.CarSensor
import org.junit.Assert.assertEquals
import org.junit.Test

/** The connection log's line about the car: who it is, what services and sensors it offers. */
class CarSummaryTest {
    @Test fun namesTheCarItsServicesAndSensorsInOrder() {
        val about = CarAbout("Mazda", "CX-9", 2021, sensors = setOf(CarSensor.SPEED, CarSensor.LOCATION),
            services = listOf("media sink#2", "navigation status#7", "sensors#8"))
        assertEquals("car: Mazda CX-9 2021; services: media sink#2, navigation status#7, sensors#8; sensors: LOCATION, SPEED", CarData.summary(about))
    }

    @Test fun noYearAndNoSensors() {
        assertEquals("car: Google Desktop Head Unit; services: ; sensors: none", CarData.summary(CarAbout("Google", "Desktop Head Unit")))
    }

    @Test fun noIdentityOrABlankMake() {
        assertEquals("car: unknown; services: ; sensors: none", CarData.summary(CarAbout()))
        assertEquals("car: CX-9; services: ; sensors: none", CarData.summary(CarAbout(model = "CX-9")))
    }
}
