package com.fsryan.util.timebasis.ktor.server

import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import io.ktor.client.request.basicAuth
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.authentication
import io.ktor.server.auth.basic
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Clock
import kotlin.time.Instant

class FSTimeBasisRouteTest {

    // Between 2001 and 2033, with nanosecond precision.
    private val testTime = Instant.fromEpochSeconds(
        epochSeconds = Random.nextLong(1_000_000_000L, 2_000_000_000L),
        nanosecondAdjustment = Random.nextInt(0, 1_000_000_000),
    )
    private val testClock = object: Clock {
        override fun now(): Instant = testTime
    }
    private val testProtocol = FSTimeBasisProtocol("X-Time-${Random.nextInt(0, Int.MAX_VALUE)}")
    private val testUser = "user-${Random.nextLong()}"
    private val testPassword = "password-${Random.nextLong()}"

    /** An application the way a consumer writes one, with the route installed by [installRoutes]. */
    private fun ApplicationTestBuilder.consumerApplication(installRoutes: Route.() -> Unit) {
        application {
            authentication {
                basic {
                    validate { credentials ->
                        val isTestUser = credentials.name == testUser && credentials.password == testPassword
                        if (isTestUser) UserIdPrincipal(credentials.name) else null
                    }
                }
            }
            routing {
                installRoutes()
            }
        }
    }

    @Test
    fun shouldAnswerHeadWithNoContentOutsideAuthentication() = testApplication {
        consumerApplication { fsTimeBasisRoute(clock = testClock) }

        val response = client.head("/time-basis")

        assertEquals(HttpStatusCode.NoContent, response.status)
    }

    @Test
    fun shouldCarryTheTimeInTheDefaultHeaderWithNineFractionalDigits() = testApplication {
        consumerApplication { fsTimeBasisRoute(clock = testClock) }

        val response = client.head("/time-basis")

        assertEquals(FSTimeBasisProtocol().format(testTime), response.headers[FSTimeBasisProtocol.DEFAULT_HEADER_NAME])
    }

    @Test
    fun shouldCarryTheTimeInTheHeaderTheProtocolNames() = testApplication {
        consumerApplication { fsTimeBasisRoute(protocol = testProtocol, clock = testClock) }

        val response = client.head("/time-basis")

        assertEquals(testProtocol.format(testTime), response.headers[testProtocol.headerName])
    }

    @Test
    fun shouldForbidCachingOfTheResponse() = testApplication {
        consumerApplication { fsTimeBasisRoute(clock = testClock) }

        val response = client.head("/time-basis")

        assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
    }

    @Test
    fun shouldAnswerAtThePathItWasGivenBeneathTheRouteItWasInstalledIn() = testApplication {
        val path = "/clock-${Random.nextInt(0, Int.MAX_VALUE)}"
        consumerApplication {
            route("/api/v1") {
                fsTimeBasisRoute(path = path, clock = testClock)
            }
        }

        val response = client.head("/api/v1$path")

        assertEquals(HttpStatusCode.NoContent, response.status)
    }

    @Test
    fun shouldNotAnswerGet() = testApplication {
        consumerApplication { fsTimeBasisRoute(clock = testClock) }

        val response = client.get("/time-basis")

        assertNotEquals(HttpStatusCode.NoContent, response.status)
    }

    @Test
    fun shouldRefuseACallerWithoutCredentialsInsideAuthentication() = testApplication {
        consumerApplication {
            authenticate {
                fsTimeBasisRoute(clock = testClock)
            }
        }

        val response = client.head("/time-basis")

        assertEquals(
            expected = listOf<Any?>(HttpStatusCode.Unauthorized, null),
            actual = listOf(response.status, response.headers[FSTimeBasisProtocol.DEFAULT_HEADER_NAME]),
        )
    }

    @Test
    fun shouldAnswerACallerWithCredentialsInsideAuthentication() = testApplication {
        consumerApplication {
            authenticate {
                fsTimeBasisRoute(clock = testClock)
            }
        }

        val response = client.head("/time-basis") { basicAuth(testUser, testPassword) }

        assertEquals(FSTimeBasisProtocol().format(testTime), response.headers[FSTimeBasisProtocol.DEFAULT_HEADER_NAME])
    }
}
