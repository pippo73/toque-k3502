package app.toque

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NtpServerTest {
    @Test fun onlyHostNamesAndAddressesAreAccepted() {
        for (h in listOf("pool.ntp.org", "it.pool.ntp.org", "time.google.com", "192.168.40.1", "ntp1")) assertTrue(h, NtpServer.valid(h))
        for (h in listOf("", "pool ntp.org", "pool.ntp.org;reboot", "-bad.org", "a..b", "http://pool.ntp.org", "x".repeat(254))) assertFalse(h, NtpServer.valid(h))
    }
}
