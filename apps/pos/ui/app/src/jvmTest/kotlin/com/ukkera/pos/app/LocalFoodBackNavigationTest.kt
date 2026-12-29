package com.ukkera.pos.app

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Supporting (self-authored) check of the food Back order; it proves no permission or kitchen fact. */
class LocalFoodBackNavigationTest {
    private val order = DomainId("76000000-0000-4000-8000-000000000101")
    private val station = DomainId("76000000-0000-4000-8000-000000000102")
    private val other = DomainId("76000000-0000-4000-8000-000000000103")
    private val operation = OperationId("76000000-0000-4000-8000-000000000104")
    private val revision = Revision(4)
    private val table = LocalFoodUiTableTarget(order, revision, null)

    private val pages = listOf(
        LocalFoodUiQuery.MyChecks(), LocalFoodUiQuery.MyChecks(other), LocalFoodUiQuery.Check(order), LocalFoodUiQuery.Check(order, other),
        LocalFoodUiQuery.Menu(), LocalFoodUiQuery.Menu(other), LocalFoodUiQuery.Menu(other, order, revision),
        LocalFoodUiQuery.ConfiguredStations(), LocalFoodUiQuery.ConfiguredStations(other), LocalFoodUiQuery.StationLabel(station),
        LocalFoodUiQuery.StationTasks(station), LocalFoodUiQuery.StationTasks(station, other), LocalFoodUiQuery.Task(station, other),
        LocalFoodUiQuery.Recipients(order, revision), LocalFoodUiQuery.Incoming(), LocalFoodUiQuery.IncomingKnownOrder(order),
        LocalFoodUiQuery.Collection(other), LocalFoodUiQuery.Receipt(other), LocalFoodUiQuery.PaymentOriginal(operation),
        LocalFoodUiQuery.PaymentAttempt(order, other, other, other, operation), LocalFoodUiQuery.OwnPendingPayments(other),
        LocalFoodUiQuery.Refund(other), LocalFoodUiQuery.Claim(other), LocalFoodUiQuery.OwnClaims(other),
        LocalFoodUiQuery.TableAssignment(order, revision), LocalFoodUiQuery.FloorDirectory(), LocalFoodUiQuery.FloorDirectory(other, table),
        LocalFoodUiQuery.FloorTables(other, other, table), LocalFoodUiQuery.TableDefinition(other), LocalFoodUiQuery.TableDefinition(other, table),
    )

    @Test fun backAlwaysReachesTheDestinationsOwnPageAndThenLeavesIt() {
        val destinations = listOf(
            LocalWorkflow.FOOD to LocalFoodUiQuery.MyChecks(), LocalWorkflow.FOOD to LocalFoodUiQuery.Check(order),
            LocalWorkflow.FOOD to LocalFoodUiQuery.FloorDirectory(), LocalWorkflow.KITCHEN to LocalFoodUiQuery.ConfiguredStations(),
            LocalWorkflow.KITCHEN to LocalFoodUiQuery.StationLabel(station), LocalWorkflow.FULFILLMENT to LocalFoodUiQuery.MyChecks(),
        )
        for ((workflow, root) in destinations) for (page in pages.filter { it.canAppearIn(workflow) }) {
            val seen = mutableSetOf<LocalFoodUiQuery>()
            var current: LocalFoodUiQuery? = page
            var last = page
            while (current != null) {
                assertTrue(seen.add(current), "Back loops from $page in $workflow/$root")
                last = current
                current = current.backTarget(root, workflow)
            }
            assertEquals(root, last, "Back from $page in $workflow")
        }
    }

    @Test fun backGoesUpOneLevelAtATime() {
        val checks = LocalFoodUiQuery.MyChecks()
        assertEquals(LocalFoodUiQuery.Check(order), LocalFoodUiQuery.Menu(null, order, revision).backTarget(checks, LocalWorkflow.FOOD))
        assertEquals(LocalFoodUiQuery.StationTasks(station),
            LocalFoodUiQuery.Task(station, other).backTarget(LocalFoodUiQuery.ConfiguredStations(), LocalWorkflow.KITCHEN))
        assertEquals(LocalFoodUiQuery.TableAssignment(order, revision),
            LocalFoodUiQuery.FloorDirectory(assignment = table).backTarget(checks, LocalWorkflow.FOOD))
        assertNull(checks.backTarget(checks, LocalWorkflow.FOOD))
    }
}
