# GOAL SCANNER NB 1.1

## Build
GitHub Actions builds the Android debug APK from this branch.

## Data providers
- Football: SportAPI free tier (1,000 requests/day, 7,000/month) for wider league coverage; ESPN global soccer scoreboard is the no-key fallback.
- Hockey: Ice Hockey API free key, filtered to men's senior competitions; ESPN NHL scoreboard is the no-key fallback.
- Basketball: SportAPI free tier; ESPN NBA scoreboard is the no-key fallback.
- Handball: Handball API free key. The API key is stored locally in Android app preferences.

No NB-Bet Premium integration is claimed. The app uses match data providers; it does not currently import bookmaker odds.

## Important
- Provider coverage varies by country and league.
- The HIGH label is based on the model's estimated over probability and requires at least five recent matches for each team.
- Hot Trend counts only forecasts made by this installed app before kickoff and later checked against final results. It starts accumulating after installation; it is not backfilled with invented predictions.
- Cached data is marked with its last update time and a stale-data warning.
