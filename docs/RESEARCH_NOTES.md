# Research Notes (for the paper)

## Legal / ethical framing
- **Precedents to cite:** youtube-dl DMCA takedown and its reinstatement (GitHub, 2020), the RIAA's claims about "rolling cipher" circumvention, Vanced's shutdown (Google C&D, 2022), and NewPipe being continuously available on F-Droid.
- **Trademark:** "uTube" is confusingly similar to the YouTube mark. Use a neutral name and avoid YouTube logos or branding in any public build.
- **Recommendation:** keep the project as a private research prototype. Don't publish it to the Play Store or distribute it publicly. Get ethics or IRB sign-off if any user study is involved.

## Measurable research questions
1. **Revenue impact:** how many ad impressions per hour of viewing are lost, and what is the estimated CPM loss per user?
2. **Detection arms race:** how often does extraction break? Track the mean time-to-fix (MTTF) after YouTube player updates, using the commit history of NewPipe, yt-dlp and similar projects.
3. **Countermeasures:** how effective are PoToken / BotGuard, SABR streaming, and client attestation (Play Integrity)?
4. **Privacy:** how many tracking requests do the official app and the clone make? Compare captured network traffic.
5. **User motivation:** do people use clients like this because of ads, price, privacy or features? A survey would answer this.

## Suggested metrics and tooling

- Network capture: `mitmproxy` / PCAPdroid. Count requests to `doubleclick`, `googleads`, `/pagead/` and `/ptracking`.
- Breakage log: date, cause (sig, n-param, PoToken, SABR) and time to fix.
- Battery and data usage: Android Battery Historian, compared against the official app.

## Reference projects

NewPipe, LibreTube, ReVanced, InnerTune, Metrolist, ViMusic, yt-dlp, Piped, Invidious.
