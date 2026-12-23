
package com.example.gymtrack.workout

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.gymtrack.data.GymTrackDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutDaoTest {

    private lateinit var database: GymTrackDatabase
    private lateinit var dao: WorkoutDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        database = Room.inMemoryDatabaseBuilder(
            context,
            GymTrackDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()

        dao = database.workoutDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun createPlan(
        name: String = "Push Pull Legs",
        createdAt: Long = 1000L
    ): Long {
        return dao.insertPlan(
            WorkoutPlanEntity(
                name = name,
                createdAt = createdAt
            )
        )
    }

    private suspend fun createDay(
        planId: Long,
        name: String = "Chest",
        weekday: String = "MONDAY",
        orderIndex: Int = 0
    ): Long {
        return dao.insertDay(
            WorkoutDayEntity(
                planId = planId,
                name = name,
                weekday = weekday,
                orderIndex = orderIndex
            )
        )
    }

    @Test
    fun insertPlanAndGetPlan_returnsInsertedPlan() = runBlocking {
        val planId = createPlan()

        val result = dao.getPlan(planId)

        Assert.assertNotNull(result)
        Assert.assertEquals("Push Pull Legs", result?.name)
        Assert.assertEquals(planId, result?.id)
    }

    @Test
    fun createPlanWithDays_insertsPlanAndAllDays() = runBlocking {
        val planId = dao.createPlanWithDays(
            WorkoutPlanEntity(
                name = "Full Body",
                createdAt = 2000L
            ),
            listOf(
                WorkoutDayEntity(
                    planId = 0,
                    name = "Upper Body",
                    weekday = "MONDAY",
                    orderIndex = 0
                ),
                WorkoutDayEntity(
                    planId = 0,
                    name = "Lower Body",
                    weekday = "WEDNESDAY",
                    orderIndex = 1
                )
            )
        )

        val plan = dao.getPlan(planId)
        val days = dao.getDays(planId)

        Assert.assertNotNull(plan)
        Assert.assertEquals(2, days.size)
        Assert.assertTrue(days.all { it.planId == planId })
        Assert.assertEquals("Upper Body", days[0].name)
        Assert.assertEquals("Lower Body", days[1].name)
    }

    @Test
    fun observePlans_excludesArchivedPlansAndOrdersByCreatedAt() = runBlocking {
        val olderId = createPlan("Older", 100L)
        val newerId = createPlan("Newer", 200L)
        val archivedId = createPlan("Archived", 300L)

        dao.archivePlan(archivedId)

        val plans = dao.observePlans().first()

        Assert.assertEquals(2, plans.size)
        Assert.assertEquals(newerId, plans[0].id)
        Assert.assertEquals(olderId, plans[1].id)
        Assert.assertFalse(plans.any { it.id == archivedId })
    }

    @Test
    fun getDays_excludesArchivedDaysAndOrdersByOrderIndex() = runBlocking {
        val planId = createPlan()

        val secondId = createDay(
            planId = planId,
            name = "Back",
            weekday = "TUESDAY",
            orderIndex = 2
        )

        val firstId = createDay(
            planId = planId,
            name = "Chest",
            weekday = "MONDAY",
            orderIndex = 0
        )

        val archivedId = createDay(
            planId = planId,
            name = "Legs",
            weekday = "FRIDAY",
            orderIndex = 1
        )

        dao.archiveDay(archivedId)

        val days = dao.getDays(planId)

        Assert.assertEquals(2, days.size)
        Assert.assertEquals(firstId, days[0].id)
        Assert.assertEquals(secondId, days[1].id)
    }

    @Test
    fun observeDayWithPlanName_returnsDayAndParentPlanName() = runBlocking {
        val planId = createPlan("Strength Plan")
        val dayId = createDay(planId, "Chest Day")

        val result = dao.observeDayWithPlanName(dayId).first()

        Assert.assertNotNull(result)
        Assert.assertEquals("Chest Day", result?.day?.name)
        Assert.assertEquals("Strength Plan", result?.planName)
    }

    @Test
    fun observeDayWithPlanName_returnsNullWhenDayIsArchived() = runBlocking {
        val planId = createPlan()
        val dayId = createDay(planId)

        dao.archiveDay(dayId)

        val result = dao.observeDayWithPlanName(dayId).first()

        Assert.assertNull(result)
    }

    @Test
    fun applyPlanEdit_updatesInsertsArchivesAndDeletesDays() = runBlocking {
        val planId = createPlan("Original Plan")

        val updatedDayId = createDay(
            planId,
            "Chest",
            "MONDAY",
            0
        )

        val deletedDayId = createDay(
            planId,
            "Back",
            "TUESDAY",
            1
        )

        val archivedDayId = createDay(
            planId,
            "Legs",
            "WEDNESDAY",
            2
        )

        dao.applyPlanEdit(
            planId = planId,
            name = "Updated Plan",
            updates = listOf(
                WorkoutDayEntity(
                    id = updatedDayId,
                    planId = planId,
                    name = "Upper Body",
                    weekday = "THURSDAY",
                    orderIndex = 0
                )
            ),
            inserts = listOf(
                WorkoutDayEntity(
                    planId = planId,
                    name = "Shoulders",
                    weekday = "FRIDAY",
                    orderIndex = 1
                )
            ),
            deleteIds = listOf(deletedDayId),
            archiveIds = listOf(archivedDayId)
        )

        val plan = dao.getPlan(planId)
        val days = dao.getDays(planId)
        val allDays = dao.getAllDaysIncludingArchived(planId)

        Assert.assertEquals("Updated Plan", plan?.name)
        Assert.assertEquals(2, days.size)
        Assert.assertEquals("Upper Body", days[0].name)
        Assert.assertEquals("Shoulders", days[1].name)

        Assert.assertNull(dao.getDay(deletedDayId))
        Assert.assertTrue(
            allDays.any {
                it.id == archivedDayId && it.isArchived
            }
        )
    }

    @Test
    fun archivePlanWithDays_archivesPlanAndAllItsDays() = runBlocking {
        val planId = createPlan()
        val firstDayId = createDay(planId, "Chest")
        val secondDayId = createDay(
            planId,
            "Back",
            "TUESDAY",
            1
        )

        dao.archivePlanWithDays(planId)

        Assert.assertNull(dao.getPlan(planId))

        val allDays = dao.getAllDaysIncludingArchived(planId)

        Assert.assertEquals(2, allDays.size)
        Assert.assertTrue(allDays.all { it.isArchived })
        Assert.assertTrue(allDays.any { it.id == firstDayId })
        Assert.assertTrue(allDays.any { it.id == secondDayId })
    }

    @Test
    fun deletePlanById_cascadesAndDeletesItsDays() = runBlocking {
        val planId = createPlan()
        createDay(planId)

        dao.deletePlanById(planId)

        Assert.assertNull(dao.getPlan(planId))
        Assert.assertTrue(
            dao.getAllDaysIncludingArchived(planId).isEmpty()
        )
    }

    @Test
    fun maxOrderIndex_returnsMinusOneWhenPlanHasNoDays() = runBlocking {
        val planId = createPlan()

        Assert.assertEquals(-1, dao.maxOrderIndex(planId))
    }

    @Test
    fun maxOrderIndex_returnsHighestOrderIndex() = runBlocking {
        val planId = createPlan()

        createDay(planId, "Chest", "MONDAY", 0)
        createDay(planId, "Back", "TUESDAY", 3)

        Assert.assertEquals(3, dao.maxOrderIndex(planId))
    }

    @Test
    fun renamePlan_updatesPlanName() = runBlocking {
        val planId = createPlan()

        dao.renamePlan(planId, "New Name")

        Assert.assertEquals("New Name", dao.getPlan(planId)?.name)
    }

    @Test
    fun updateDay_changesDayInformation() = runBlocking {
        val planId = createPlan()
        val dayId = createDay(planId)

        val original = dao.getDay(dayId)!!

        dao.updateDay(
            original.copy(
                name = "Updated Chest",
                weekday = "FRIDAY"
            )
        )

        val updated = dao.getDay(dayId)

        Assert.assertEquals("Updated Chest", updated?.name)
        Assert.assertEquals("FRIDAY", updated?.weekday)
    }

    @Test
    fun deleteDayById_removesOnlySelectedDay() = runBlocking {
        val planId = createPlan()
        val firstId = createDay(planId, "Chest")
        val secondId = createDay(
            planId,
            "Back",
            "TUESDAY",
            1
        )

        dao.deleteDayById(firstId)

        Assert.assertNull(dao.getDay(firstId))
        Assert.assertNotNull(dao.getDay(secondId))
    }

    @Test
    fun observeAllDays_excludesArchivedDays() = runBlocking {
        val planId = createPlan()

        val activeId = createDay(planId, "Chest")
        val archivedId = createDay(
            planId,
            "Back",
            "TUESDAY",
            1
        )

        dao.archiveDay(archivedId)

        val days = dao.observeAllDays().first()

        Assert.assertEquals(1, days.size)
        Assert.assertEquals(activeId, days.first().id)
    }
}
