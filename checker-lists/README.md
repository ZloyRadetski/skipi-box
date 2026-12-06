# Checker lists

Lists for the site checker of SKIPI. The app ships a copy of these files and downloads newer ones from the `main`
branch of this repository; a downloaded file replaces the shipped one only when its `version` is higher.

- `services.json`: services shown by name (ChatGPT, YouTube...). `unavailableMarkers` is text in the answer that means
  "not available in your region". `searchUrl` (optional) is what the server search opens instead of `url`: the search
  only sees whether the answer is 2xx, so it needs an address that answers 2xx wherever the service works.
- `ru.json`, `ir.json`, `cn.json`: control sites of a country.
  - `local`: sites inside the country, open even under a whitelist;
  - `foreign`: neutral foreign sites, not blocked in the country;
  - `blocked`: sites the country is known to block.

An entry is a domain (opened over HTTPS), a link, or an IP address with an optional port (a TCP connect).

When you change a file, raise its `version` and copy it to
`shared/ui/src/commonMain/composeResources/files/checker/` (a test checks that both copies match).
