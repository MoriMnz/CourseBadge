package com.example.coursebadge.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.coursebadge.ui.components.InteractiveCourseCard
import com.example.coursebadge.ui.theme.CourseBadgeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Requirement 2: instrumented Compose UI test.
 *
 * These run on a device or emulator, not the JVM, because Compose needs a real
 * Android runtime to lay out and draw. createComposeRule() hosts one composable
 * at a time, so each test sets up exactly the state it is checking and nothing
 * else - no ViewModel, no database, no network.
 */
@RunWith(AndroidJUnit4::class)
class CourseCardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun card_displaysCourseTitleCodeAndCredits() {
        composeTestRule.setContent {
            CourseBadgeTheme {
                InteractiveCourseCard(
                    courseCode = "E T 483",
                    title = "Mobile App Programming",
                    credits = 3,
                    instructor = "Dr. Saleem Masadeh",
                    instructorImageUrl = "",
                    prerequisite = null,
                    tags = listOf("Kotlin", "Compose"),
                    isEnrolled = false,
                    isPrereqSatisfied = true,
                    canEnroll = true,
                    isOverrideActive = false,
                    onTogglePrereq = { },
                    onToggleEnrollment = { },
                    onCardClick = { }
                )
            }
        }

        composeTestRule.onNodeWithText("Mobile App Programming").assertIsDisplayed()
        composeTestRule.onNodeWithText("E T 483").assertIsDisplayed()
        // The card renders the credit count as "3 CREDITS", so the assertion
        // has to match that exact string and not just the number
        composeTestRule.onNodeWithText("3 CREDITS").assertIsDisplayed()
        composeTestRule.onNodeWithText("Instructor: Dr. Saleem Masadeh").assertIsDisplayed()
    }

    @Test
    fun card_withoutPrerequisite_showsNoneAndEnablesEnroll() {
        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(prerequisite = null, isPrereqSatisfied = true, canEnroll = true)
            }
        }

        composeTestRule.onNodeWithText("Prerequisites: None").assertIsDisplayed()
        composeTestRule.onNodeWithText("Enroll").assertIsEnabled()
    }

    @Test
    fun card_withMissingPrerequisite_showsWarningChipAndDisablesEnroll() {
        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(
                    prerequisite = "E T 382 (Advanced Software Systems)",
                    isPrereqSatisfied = false,
                    canEnroll = false
                )
            }
        }

        composeTestRule
            .onNodeWithText("Prereq: E T 382 (Advanced Software Systems)")
            .assertIsDisplayed()
        // The warning chip is the whole point of this test: a course the
        // student cannot take has to say so, not just fail silently
        composeTestRule.onNodeWithText("Prerequisite missing").assertIsDisplayed()
        composeTestRule.onNodeWithText("Enroll").assertIsNotEnabled()
    }

    @Test
    fun card_withSatisfiedPrerequisite_showsSatisfiedChip() {
        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(
                    prerequisite = "E T 182 (Digital Logic)",
                    isPrereqSatisfied = true,
                    canEnroll = true
                )
            }
        }

        composeTestRule.onNodeWithText("Prerequisite satisfied").assertIsDisplayed()
        composeTestRule.onNodeWithText("Enroll").assertIsEnabled()
    }

    @Test
    fun card_withOverrideActive_showsOverriddenChipAndDisablesIt() {
        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(
                    prerequisite = "E T 382",
                    isPrereqSatisfied = true,
                    canEnroll = true,
                    isOverrideActive = true
                )
            }
        }

        composeTestRule.onNodeWithText("Satisfied (overridden)").assertIsDisplayed()
        // Clicking it could not change anything while the global switch is on,
        // so it is disabled rather than being a no-op the user can't explain
        composeTestRule.onNodeWithText("Satisfied (overridden)").assertIsNotEnabled()
    }

    @Test
    fun enrolledCard_showsUnenrollInstead() {
        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(prerequisite = null, isPrereqSatisfied = true, canEnroll = true, isEnrolled = true)
            }
        }

        composeTestRule.onNodeWithText("Unenroll").assertIsDisplayed()
    }

    @Test
    fun tappingEnroll_firesTheCallbackOnce() {
        var enrollClicks = 0

        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(
                    prerequisite = null,
                    isPrereqSatisfied = true,
                    canEnroll = true,
                    onToggleEnrollment = { enrollClicks++ }
                )
            }
        }

        composeTestRule.onNodeWithText("Enroll").performClick()

        assertEquals(1, enrollClicks)
    }

    @Test
    fun disabledEnrollButton_doesNotFireTheCallback() {
        var enrollClicks = 0

        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(
                    prerequisite = "E T 382",
                    isPrereqSatisfied = false,
                    canEnroll = false,
                    onToggleEnrollment = { enrollClicks++ }
                )
            }
        }

        composeTestRule.onNodeWithText("Enroll").performClick()

        // The guard has to hold at the UI layer too, not only in the ViewModel
        assertTrue("a disabled button must not call back", enrollClicks == 0)
    }

    @Test
    fun tappingTheCard_navigatesToDetail() {
        var cardClicks = 0

        composeTestRule.setContent {
            CourseBadgeTheme {
                TestCard(
                    prerequisite = null,
                    isPrereqSatisfied = true,
                    canEnroll = true,
                    onCardClick = { cardClicks++ }
                )
            }
        }

        composeTestRule.onNodeWithText("Mobile App Programming").performClick()

        assertEquals(1, cardClicks)
    }

    // One place to build a card so each test only states what it is actually
    // varying, instead of repeating fourteen arguments
    @androidx.compose.runtime.Composable
    private fun TestCard(
        prerequisite: String?,
        isPrereqSatisfied: Boolean,
        canEnroll: Boolean,
        isEnrolled: Boolean = false,
        isOverrideActive: Boolean = false,
        onTogglePrereq: () -> Unit = { },
        onToggleEnrollment: () -> Unit = { },
        onCardClick: () -> Unit = { }
    ) {
        InteractiveCourseCard(
            courseCode = "E T 483",
            title = "Mobile App Programming",
            credits = 3,
            instructor = "Dr. Saleem Masadeh",
            instructorImageUrl = "",
            prerequisite = prerequisite,
            tags = listOf("Kotlin", "Compose"),
            isEnrolled = isEnrolled,
            isPrereqSatisfied = isPrereqSatisfied,
            canEnroll = canEnroll,
            isOverrideActive = isOverrideActive,
            onTogglePrereq = onTogglePrereq,
            onToggleEnrollment = onToggleEnrollment,
            onCardClick = onCardClick
        )
    }
}
