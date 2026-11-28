# Plan: Settings tab replaces Profile, mood moves into the app, periodic check-ins (#273)

Status: approved Nov 27 2026, not started. Big change, done slowly, one group at a time.

## Goal

The Profile tab is left over from gamification. It holds a Settings shortcut, the name, an avatar,
the share wrap-up and the mood calendar. After this change:

- The fifth tab is **Settings**. The Profile tab and screen are gone.
- The **name** is a row in Settings > General. Tapping the Home greeting opens that page.
- The **avatar** and the **share wrap-up** are deleted.
- **Mood** can be checked in several times a day. A day's mood is the average of its check-ins,
  shown as a percentage. Mood has one on/off switch and sits next to the data it gets compared with.

Rule: at most two icons in any top app bar. Home keeps Stats + Calendar, and nothing gets added there.

## Decisions

| Topic | Decision |
|---|---|
| Fifth tab | Settings, opening the existing landing list. No back arrow when shown as a tab. |
| Name | Settings > General row with the existing `TextInputDialog`. Tapping the Home greeting goes to `SettingsPage.GENERAL`. |
| Avatar | Deleted: UI, `ProfileImageStore`, the stored file. |
| Share wrap-up | Deleted: dialog, `WrapUpImageGenerator`, its strings, the FileProvider path if nothing else uses it. |
| Mood switch | "Mood check-ins", **on by default**. It's existing behaviour that moves to new places. Off hides every mood UI and prompt. Data stays stored and in backups. |
| Check-in frequency | Setting "Ask how I feel": **Once, at the end of the day** (default, today's behaviour), Every 2 h, Every 3 h, Every 4 h. |
| Day mood | Average of the day's check-ins as a percentage: Bad = 0, OK = 50, Great = 100. |
| Colour bands | Rounded whole percent: **0-33 red (Bad), 34-66 yellow (OK), 67-100 green (Great)**. One check-in maps to the same face and colour as today. |
| Viewing | New Stats page **Mood**: month average + split, calendar, comparisons. Calendar day view shows the day's mood. |
| Comparisons | On the **Mood page**, not Patterns: mood vs **focus** (moved from Patterns) and mood vs **tasks done** (new). |
| Mood patterns | Patterns gets real mood patterns: happiest weekday, lowest weekday, best time of day. |
| Face order | **Worst first everywhere**: Bad left, OK, Great right (picker, Home card, split bar, day sheet). Reads like a scale from low to high. Replaces `MoodsBestFirst`. |
| Home card | No "Turn off" button. The guides explain the switch. |
| Stats overview | Mood row **above Patterns**, with a sparkline like Time/Tasks/Habits. |

## Data model (DB v9)

- New table `mood_checkins`: `id` (UUID string like the other tables), `dayKey` (`yyyy-MM-dd`, the
  day it belongs to), `rating` (`DayRating.value`, 1-3), `createdAt` (Instant). Index on `dayKey`.
- `MIGRATION_8_9`: copy every `day_ratings` row as one check-in (same `dayKey`, `rating`,
  `createdAt`), then drop `day_ratings`. The same migration drops `user_profile.profileImagePath`
  and `accountCreated` (a table rebuild, as `Migrations.kt:147` already does for this table).
- `DayRatingEntity` / `DayRatingDao` / `DayRatingRepository` become `MoodCheckIn*`. The `DayRating`
  enum stays as the three-step scale (rename to `Mood` only if it reads better at the call sites).
- `MoodStats`:
  - `percent(checkIns): Int?` = round((average value - 1) / 2 * 100), null for no check-ins.
  - `band(percent): DayRating` uses the bands above.
  - `byDay` returns `Map<LocalDate, Int>` (percent). The calendar and split bar colour by `band`.
  - `percentages` counts days per band for the split bar.
  - Unit tests: boundaries 33/34 and 66/67, a single check-in of each face, mixed days (Bad + Great =
    50 → yellow, OK + OK + Great = 67 → green).
- Backups: write `moodCheckIns`. Old backups still import: each `dayRatings` entry becomes one
  check-in, and an old `profileImagePath` / `accountCreated` is ignored.

## Prompting

- **End of day only**: as today. The evening notification carries Bad/OK/Great while the day has no
  check-in, and the Home card appears from the checkup time until there is one.
- **Periodic**: prompts at the chosen interval from a start time (new setting, default 09:00) up to
  the evening checkup. The evening checkup is always the last prompt of the day.
  - One-alarm chain (like habits, see the stress-test notes): only the next prompt is scheduled.
    The receiver posts the prompt and schedules the one after. Rescheduled on boot, on time
    change and when the settings change. Inexact alarms are fine, so no exact-alarm permission is
    needed for this.
  - New notification channel "Mood check-ins" with Bad/OK/Great actions, so people can mute it
    separately from the evening summary.
  - Don't bother: one notification id, so a new prompt replaces an unanswered one. A prompt is
    skipped if a check-in was logged within the last half interval. An unanswered prompt logs nothing.
  - The day comes from post time (as `showEndOfDayNotification` already does). The timestamp is the
    tap time.
- **Home card**: "How are you feeling?" with the three faces. It shows while the latest prompt
  (periodic or evening) is unanswered, and a tap adds a check-in. There is no turn-off button on the
  card; the switch lives in Settings and the guides point to it.
- **Switch off**: no prompts, no notification actions, no Home card. The evening notification stays,
  since it also lists open items.

## Editing a day

Tapping a day in the Stats Mood calendar or the Calendar day view (today and past days only) opens a
sheet:
- the day's percentage and face at the top,
- its check-ins as a list (time + face), each removable,
- the face row adds a check-in.

In "end of day only" mode, a day that already has one check-in gets it **replaced** when you pick a
face, so the sheet works like today for people who never use periodic check-ins.

## Groups

### Group 1: Settings tab, Profile removed (UI)

- `BottomNavItem`: replace `Profile` with `Settings` (route `settings`, Settings outlined/filled
  icons, pick a tab colour). Update `BottomNavItems`.
- `MainScreen`: the Settings landing becomes the tab composable. Point `AppRoute.SETTINGS` at the tab
  route (with tab navigation semantics) so existing callers and targets keep working. Subpages stack
  on top and hide the bottom bar.
- `SettingsScreen`: make `onNavigateBack` optional, with no back icon when it's null.
- Remove anything that targets the `profile` route (widgets, notifications, shortcuts).
- Delete `ProfileScreen.kt`. The mood composables (`MoodCalendar`, `MoodDistributionBar`,
  `MoodPickerSheet`, `RateTodayCard`) stay for Group 4.

Temporary state: until Group 4, mood can only be logged from the notification. Groups 1-4 ship
together, so no release has mood missing.

### Group 2: Name in Settings, avatar and wrap-up deleted

- `GeneralSettingsPage`: "Name" row (subtitle = current name) that opens `TextInputDialog` and calls
  `UserViewModel.updateName`.
- `HomeScreen`: make the greeting clickable and open `SettingsPage.GENERAL.route`, with a content
  description.
- Delete `ProfileImageStore`, `UserViewModel.updateProfileImage`, `WrapUpImageGenerator`, the photo
  picker and the share code. On first start after the update, delete the `profile/` image directory.
- Strings: delete the unused `user*` / `navigationProfile` strings, and remove them in Crowdin too
  (the delete/add rule from 2.5.0).

### Group 3: Check-in data model (backend, no UI change)

- Everything in "Data model" above: entity, DAO, repository, `MIGRATION_8_9` + migration test,
  `MoodStats` percent/band + unit tests, backup write/read + old-format import test.
- Existing callers (`DayRatingReceiver`, evening notification, Patterns) move to check-ins. They
  behave the same as before because the frequency is still "once".

### Group 4: Mood switch and new homes (UI)

- Settings > General: "Mood check-ins" switch. Frequency and start time come in Group 5.
- Home: the check-in card (end-of-day logic for now).
- Face order: replace `MoodsBestFirst` with a worst-first order (Bad, OK, Great) and use it in
  the picker, Home card, split bar, day sheet and comparison bars.
- Stats: new `StatsPage.MOOD` (route `statistics/mood`), declared before `PATTERNS`. Same order as
  the other stats pages (headline first, grid-like view later), top to bottom:
  1. "Average mood" title, then the month's average as the headline (like "total" on Time and
     Tasks) with the band's face next to it, rated days and the previous month below,
  2. the month calendar with compact cells: one band-coloured circle with the percent inside instead
     of a face + percent line, which roughly halves the calendar's height (faces stay in the day
     sheet and the picker). Days of the previous and next month fill the first and last rows,
     greyed out: grey day number, no mood, not tappable. Past ones get a faint **filled** circle,
     upcoming ones (other month or the shown month's future days) a faint **empty** ring, so the
     grid is always full and past and upcoming are easy to tell apart,
  3. "Focus by mood" (moved from Patterns) and "Tasks by mood",
  4. the all-time split bar at the bottom.
  Tapping a day opens the day sheet. An empty state shows when nothing is rated.
- Stats overview: Mood row above Patterns, only when the switch is on. The summary is the week's
  average ("64%, up from 58%"). The sparkline shows each day's percent on a **fixed 0-100 scale**
  (not scaled to the week's max, or 45 → 50 would look like a big swing). The line uses a vertical
  gradient (red bottom, yellow middle, green top), so it turns green as it rises. Unrated days
  between two rated ones are bridged by a **grey dotted line**. A week with no check-ins is a grey
  dotted line straight across at 50 (the OK baseline). A single rated day is a dot. Separate
  `MoodSparkline` next to `Sparkline`.
- Calendar: the day view shows the day's face + percentage and opens the day sheet.
- Switch off hides the Mood page row, the Patterns mood cards, the Calendar mood and the Home card.
- Emulator review with test data (months of check-ins, some days with several).

### Group 5: Periodic check-ins

- Settings: "Ask how I feel" (frequency) and "First check-in" (start time, only shown when periodic).
  These go on the page that holds the mood switch.
- Everything in "Prompting" above: alarm chain, channel, skip/replace rules, Home card for periodic
  prompts, reschedule hooks.
- Tests: next-prompt calculation (pure function: interval, start, checkup time, last check-in →
  next time or none), receiver posts + reschedules, skip when recently checked in.

### Group 6: Mood comparisons and mood patterns

- Mood page: "Focus by mood" (moved out of `StatsPatternsScreen`, now by band) and "Tasks by mood"
  (average tasks completed, one-off + recurring occurrences, per rated day, per band). Only shown
  once enough rated days exist (reuse the existing threshold).
- Patterns: mood highlights as `HighlightRow`s in the existing highlights block, same window:
  - happiest weekday and lowest weekday (average day percent per weekday, needs enough rated
    days per weekday),
  - best time of day (average check-in by day part, reusing `DayPart`), only when the check-ins
    span at least two day parts, so it stays hidden for end-of-day-only users.
- Calculations in `util/stats` with unit tests.

### Group 7: Docs, store text, release

- `docs/getting-started.md`: tab table (Settings instead of Profile), how to open Settings,
  replace "Your profile" with a mood section (switch, frequency, day percentage, colours) and a line
  about changing the name.
- `docs/stats.md`: Mood page (average, calendar, Focus/Tasks by mood), mood highlights in
  Patterns, fix the Profile link.
- The guides say where to turn mood check-ins off, since the Home card has no button for it.
- `docs/backup-and-restore.md`: "your profile and mood ratings" becomes "your name and mood
  check-ins".
- `fastlane/.../full_description.txt`: update the Mood Calendar bullet.
- Crowdin: new strings, removed strings.

## Out of scope

- Check-ins triggered by task reminders or completions (the issue's other idea). Revisit after
  periodic check-ins have been used for a while.
- Mood vs habits and skips in Patterns.
- Any other content for the fifth tab.
