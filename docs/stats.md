# Statistics

Statistics show how your focus time, tasks, habits and goals add up: today, over a week, month or year, and in patterns over the last few weeks.

<p align="center" class="screenshot">
  <img src="images/stats-overview.png" width="300" alt="The statistics overview: Today tiles, the Focus and tasks chart for the last 7 days, and the This week rows">
</p>

## Open statistics

On Home, tap the chart button at the top right. The overview has three parts:

- **Today**: tasks done, focus time, and how much of your [daily focus target](focus.md#daily-focus-target) you've reached. It shows "-" on days without a target.
- **Focus and tasks**: a chart of the last 7 days, with focus time in green and completed tasks in blue. Tap or drag along it to see a day's numbers.
- **This week**: one row each for **Time**, **Tasks**, **Habits**, **Goals**, **Mood** and **Patterns**, with a short summary. Tap a row to open its page.

## Weeks, months and years

The **Time**, **Tasks** and **Habits** pages show one period at a time. Pick **Week**, **Month** or **Year** and use the arrows to go back in time.

Changes are always compared like for like. For a finished period, Timety compares it with the one before. For the current one, it compares the same number of days, for example "this week so far vs the same days last week". The page says which.

Once you use [tags](tags.md), pills at the top of these pages filter them by tag.

## Time

Your focus time per day, week or month, plus:

- **Avg session**: how long your sessions usually are.
- **Days goal met**: on how many days you reached your daily focus target.
- **Distractions** you logged during sessions.
- **By tag** and **By target**: where your time went. A session with two tags counts under both.

## Tasks

Tasks completed and created over the period, plus:

- **Done by due date**: how many of the completed tasks were finished in time.
- **By tag**: completed tasks per tag.
- **Typical time to finish**: how many days tasks usually take from creating them to checking them off.
- Average focus time by task size (**Effort**). This only counts tasks that were a focus target, and covers all time.

Tasks closed as **Won't do** never count as completed, so they don't change these numbers. They still count as created, and a line under the chart says how many you closed this way, for example **Won't do: 4**. It's hidden when there are none.

## Habits

The share of expected check-ins you made in the period, and under **Your habits**, one row per habit with its rate, current streak and best streak. See [Streaks](habits/index.md#streaks) for how streaks are counted.

[Paused](habits/index.md#pause-a-habit) days aren't expected, so they don't lower a rate or break a streak. To see when you paused:

- A habit's row says when it was paused in the period and for how long, for example "Paused Oct 12 – Oct 18 · 7 days".
- When all habits were paused, a line under the total says so, and the chart greys out the paused days.

## Goals

How many goals are **Active**, **Behind** and **Completed**. Each active goal has a bar with a mark showing where a steady pace would put you today, and when you'll finish at your current pace. Completed goals show how early or late you finished. Tag pills filter this page too. See [Goals](goals.md).

## Mood

How you felt, from your [mood check-ins](getting-started.md#mood-check-ins). The page is hidden when they're turned off.

<p align="center" class="screenshot">
  <img src="images/stats-mood.png" width="300" alt="The Mood page: the average mood for November 2026 and a calendar with a colored circle and a percentage for each rated day">
</p>

- **Average mood**: the average of the month's rated days, next to the month before.
- The calendar shows each rated day with its percentage and color. Tap a day to see its check-ins, add one or remove one.
- **Focus by mood** and **Tasks by mood**: your average focus time and completed tasks on bad, okay and great days over the last 12 weeks. They appear once you've rated at least 14 days, and only compare moods you've had on at least 3 days.
- **All-time mood**: how all your rated days split into bad, okay and great.

## Patterns

Patterns look at the last 12 weeks to show your habits over time, once there's enough data:

- **Peak focus time**, **Busiest day for tasks**, and how many minutes into a session you're **Typically distracted after**.
- **Happiest weekday** and **Lowest weekday**: the days with your best and worst average mood.
- **Best time of day for your mood**: when you feel best. This needs several mood check-ins a day, so it doesn't appear if you're only asked in the evening.
- **When you focus**: a grid of weekdays and times of day. A stronger color means more minutes.
- **By weekday**: your average focus time per weekday.
- **When you check in habits**: what time of day you usually do them.
- **First week after a pause**: how well you kept your habits in the 7 days after a [pause](habits/index.md#pause-a-habit) ended.
- **Paused in the past year**: on how many of the last 365 days at least one habit was paused. Unlike the rest, this looks back a full year.

<details>
<summary>Can I get my raw data?</summary>

Yes. **Settings › Data &amp; Backup › Export JSON Data** saves everything in a JSON file you can open in other tools. See [Backup and restore](backup-and-restore.md).

</details>
