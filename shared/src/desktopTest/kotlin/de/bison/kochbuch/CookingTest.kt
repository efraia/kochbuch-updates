package de.bison.kochbuch

import de.bison.kochbuch.ui.CookStep
import de.bison.kochbuch.ui.cookSteps
import kotlin.test.Test
import kotlin.test.assertEquals

class CookingTest {
    @Test
    fun schritteMitAbschnitten() {
        val s = cookSteps("1. Zwiebeln schneiden\n\n2. Anbraten\n\n— Soße\n\n1. Sahne einrühren\n\n2. Abschmecken")
        assertEquals(
            listOf(
                CookStep(null, 1, "Zwiebeln schneiden"), CookStep(null, 2, "Anbraten"),
                CookStep("Soße", 1, "Sahne einrühren"), CookStep("Soße", 2, "Abschmecken"),
            ),
            s,
        )
    }

    @Test
    fun leereZubereitung() = assertEquals(emptyList(), cookSteps(""))
}
