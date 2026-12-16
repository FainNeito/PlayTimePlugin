# Seen username history

## Public presence privacy

Anyone with `playtime.seen` can run `/seen`. The public result uses the last confirmed public observation for every offline or concealed target. A hidden join, profile/name update, or quit cannot advance this timeline. When no public observation exists yet, it reports the same missing-record result whether the player is hidden or offline. The projection begins with new public observations; older mixed history remains in storage but does not seed it. The live online line uses current viewer visibility, checked again before the async result is delivered.

### Staff fallback in 3.7.3

If the query has no public result, a viewer with both `playtime.seen` and `enthusiastaff.inspect` can see a labeled staff history result. This history can include concealed sessions. Recheck both permissions at delivery. Match stored names case-insensitively or accept a UUID, disambiguate reused names, and use the later of the matching observation and the account's lifetime last-seen timestamp. Return no private alias list. This read never populates the public timeline. A player with no PlayTime name record will still have no result by name.

The regression test first reproduced the missing historical result and then a stale timestamp when a logout followed the profile observation. It also covers permission revocation during lookup, ambiguity, unknown players, UUIDs, and public data taking priority.

Player suggestions for `/seen`, `/firstjoin`, and `/playtime` require the corresponding command permission and omit targets hidden by Staff Mode, vanish metadata, or Bukkit visibility. `/playtime` only suggests other players with `playtime.others`. Stored playtime for permitted users and historical first-join dates are not a presence check.

## Requirements and implementation

Record username observations by player UUID, including every accepted observation in queued and recovered batches. Search /seen by current name, observed previous name, or UUID. Report reused names as ambiguous and show observation dates for previous names. Preserve current profiles and migrate existing data without claiming a username was observed before its stored last-seen time.

The migration creates player_name_history and seeds one observation from each existing player profile. Writes update the history in the same transaction as queued profile writes. Recovery journal format 5 retains each observation while formats 2 through 4 remain readable. Name lookup and database reads run asynchronously.

## Verification

- Before implementation, the queue recovery test showed that WriteBatch lacked a collection for individual observations.
- The final TEST variant passed 261 tests with no failures, errors, or skips using Java 21. This includes history persistence, reused names, queued observations, recovery journal round trip, and a MockBukkit /seen lookup for an online player by an earlier name.
- TEST's SQLite database was backed up before migration. The SHA-256-verified JAR was installed on TEST with its existing custom sound changes. After a clean restart, the plugin enabled and the user observed /seen output for online and offline players.
- TEST's migrated database contains 12 profiles and 12 history entries, with no UUID having more than one recorded username. An in-game historical-name lookup therefore remains pending until a second observed name is available on TEST.
- Production has not been updated. The MySQL path was included in the implementation but was not exercised against a running MySQL server.
