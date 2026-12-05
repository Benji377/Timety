package io.github.benji377.timety.testutil

import io.github.benji377.timety.TimetyApplication

/**
 * The application Robolectric starts (see `robolectric.properties`): it builds no container and
 * starts nothing, so no startup work races a test. [TestApplicationRule] installs the container.
 */
class TestTimetyApplication : TimetyApplication() {
    override fun startUp() = Unit
}
