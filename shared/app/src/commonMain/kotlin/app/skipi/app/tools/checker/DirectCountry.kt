// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsHttpClient
import features.tools.ipinfo.IpInfoAnalysis

/** The ISO code of the country [http] reaches the internet from; the host passes a client on the direct path. */
suspend fun directCountryCode(http: DiagnosticsHttpClient): String? =
    http.getText("https://ipwho.is", accept = "application/json")
        ?.let(IpInfoAnalysis::parseIpWhoIs)
        ?.countryCode
        ?.takeIf(String::isNotBlank)
