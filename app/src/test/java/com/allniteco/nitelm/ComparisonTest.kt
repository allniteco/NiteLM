package com.allniteco.nitelm

import com.allniteco.nitelm.core.Sides
import com.allniteco.nitelm.core.WebAnswer
import com.allniteco.nitelm.core.WebPage
import com.allniteco.nitelm.core.checkedConclusion
import com.allniteco.nitelm.core.factIn
import com.allniteco.nitelm.core.ownFacts
import com.allniteco.nitelm.core.sidesIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonTest {
    @Test fun theTwoSidesOfAQuestionAreFound() = mapOf(
        "Compare Rajshahi and Sylhet climate" to Sides("Rajshahi", "Sylhet", "climate"),
        "iPhone 17 vs Galaxy S26 battery capacity" to Sides("iPhone 17", "Galaxy S26", "battery capacity"),
        "Compare the population of Dhaka and Delhi" to Sides("Dhaka", "Delhi", "population"),
        "Which is taller, Burj Khalifa or Merdeka 118?" to Sides("Burj Khalifa", "Merdeka 118", "taller"),
        "Is Mars bigger than Venus?" to Sides("Mars", "Venus", "bigger"),
        "Compare solar and wind power in Bangladesh" to Sides("solar", "wind", "in Bangladesh power"),
    ).forEach { (question, sides) -> assertEquals(question, sides, sidesIn(question)) }

    @Test fun otherQuestionsHaveNoSides() = listOf("How do I store fresh basil so it lasts longest?", "Who won the 2026 World Cup?", "Compare Java, Kotlin and Python",
        "What is the capital of Trinidad and Tobago?", "Is it more than 5 km to the station?", "Compare them", "Compare Dhaka and Delhi. What about rain?").forEach { assertNull(it, sidesIn(it)) }

    @Test fun eachSideIsReadFromItsOwnPages() {
        fun page(title: String, text: String) = WebPage(title, "https://${title.lowercase().replace(' ', '-')}.org/a", null, text)
        val pages = listOf(page("Rajshahi weather", "Rainfall is 1,604 mm a year in this climate."), page("Sylhet weather", "Rainfall is 4,885 mm a year in this climate."))
        val read = WebAnswer("Compare Rajshahi and Sylhet climate", pages, deep = true).about("Rajshahi", "Sylhet", "climate", 500)
        assertEquals(listOf("Rajshahi weather"), read.map { it.first.title })
    }

    @Test fun aFactKeepsOnlyFiguresOfThePages() {
        val read = "Rainfall 1,604 mm. Mean 25.7 °C."
        assertEquals("Rainfall is 1604 mm", factIn("- Rainfall is 1604 mm", read, "Sylhet"))
        assertNull(factIn("- Rainfall is 1,640 mm", read, "Sylhet"))
        assertNull(factIn("Here are the facts:", read, "Sylhet"))
        assertNull("written by the model from 200 metres taller than another tower", factIn("- Merdeka 118 is more than 200 metres taller than The Burj Khalifa.", "more than 200 metres taller than The Exchange 106. Merdeka 118", "Burj Khalifa"))
        val tower = "678.9 m tall, 227 m taller than the Petronas Towers. Used by more than 200 firms."
        assertNull(factIn("- The Merdeka 118 is 227 m taller than the Statue of Liberty (1998).", "$tower 1998 118", "Burj Khalifa"))
        assertEquals("Used by more than 200 firms.", factIn("- Used by more than 200 firms.", tower, "Burj Khalifa"))
    }

    private fun check(sides: Sides, a: String, b: String, text: String) = checkedConclusion(text, sides, a, b)

    /** Each wrong one was written by the 0.8B model. */
    @Test fun aConclusionAgainstTheFactsIsLeftOut() {
        val cities = Sides("Rajshahi", "Sylhet", "climate")
        val rain = "- Rainfall is 1,604 mm" to "- Rainfall is 4,885 mm"
        assertNull(check(cities, rain.first, rain.second, "Rajshahi is warmer and has more rainfall than Sylhet, while Sylhet is cooler and has less rainfall."))
        assertNull(check(cities, rain.first, rain.second, "Rajshahi has more rainfall (1,604 mm) than Sylhet (4,885 mm)."))
        assertNotNull(check(cities, rain.first, rain.second, "Rajshahi has less rainfall (1,604 mm) than Sylhet (4,885 mm)."))
        assertNull("in different units", check(cities, "- Mean 25.7 °C", "- Mean 79 °F", "Rajshahi is cooler at 25.7 °C, while Sylhet has 79 °F."))
        assertNull(check(Sides("Dhaka", "Delhi"), "- 10,356,500 (2026)", "- 11,034,555",
            "Dhaka has a significantly higher population than Delhi, with Dhaka's 2026 figure being 10,356,500 compared to Delhi's 11,034,555."))
        val planets = Sides("Mars", "Venus")
        val size = "- 6,792 km across" to "- 12,104 km across, 0.816 Earth masses"
        assertNull(check(planets, size.first, size.second, "Mars is 6,792 km across and 0.816 Earth masses, while Venus is 12,104 km across and 0.816 Earth masses."))
        assertNotNull(check(planets, size.first, size.second, "No, Mars is not bigger than Venus. Mars is 6,792 km across, while Venus is 12,104 km across."))
        assertNull(check(planets, size.first, size.second, "Mars is not smaller than Venus. Mars is 6,792 km across, while Venus is 12,104 km across."))
        val phones = Sides("iPhone 17", "Galaxy S26")
        assertNull("another phone", check(phones, "- iPhone 17 Pro Max: 5,088 mAh", "- 4755 mAh for Galaxy S26+ and 4855 mAh for Galaxy S26 Ultra", "The iPhone 17 Pro Max has a 5,088 mAh battery, while the Galaxy S26 Ultra has a 4,755 mAh battery."))
        assertEquals("- Rated capacity is 4175 mAh for Galaxy S26.", ownFacts("- Rated capacity is 4755 mAh for Galaxy S26+.\n- Rated capacity is 4175 mAh for Galaxy S26.\n- Galaxy S26 Ultra has 4855 mAh.", "Galaxy S26"))
        assertNotNull(check(phones, "- 3,692 mAh", "- 4,300 mAh", "The iPhone 17 has a 3,692 mAh battery, while the Galaxy S26 has 4,300 mAh."))
        assertTrue(check(Sides("Burj Khalifa", "Merdeka 118"), "- 828 meters", "- 678.9 metres", "Burj Khalifa is taller, with a height of 828 meters, while Merdeka 118 is 678.9 meters tall.") != null)
    }
}
