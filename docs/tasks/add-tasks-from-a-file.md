# Add tasks from a file

Add a list of tasks and recurring tasks from a JSON file, next to the ones you already have. Use it to move from another app, or to add a long list at once, written by hand or with the help of an AI tool.

## Add the tasks

1. Go to **Settings › Data &amp; Backup** and tap **Add Tasks from File**.
2. Pick the file.
3. Timety shows what it found: how many **Tasks** and **Recurring tasks** it adds, and which items it skips and why.
4. Tap **Add**.

Nothing you already have is changed or deleted. This is different from **Import JSON Data**, which replaces all your data with a [backup](../backup-and-restore.md). A Timety backup file works here too: only its tasks, recurring tasks and their tags are added.

## Write the file

The file is plain JSON with a `tasks` list and a `recurringTasks` list. Either can be left out. The smallest file is a list of titles:

```json
{
  "tasks": [
    { "title": "Renew passport" },
    { "title": "Buy a birthday present" }
  ]
}
```

A fuller example:

```json
{
  "tasks": [
    {
      "title": "Send the quarterly report",
      "description": "Numbers are in the shared folder",
      "dueDate": "2027-01-15T10:00",
      "priority": "HIGH",
      "tags": ["Work"],
      "subtasks": ["Collect numbers", "Write the summary"],
      "reminders": ["2027-01-15T09:00"]
    },
    { "title": "Book the dentist", "dueDate": "2027-01-20" },
    { "title": "Return the library books", "status": "DONE" }
  ],
  "recurringTasks": [
    { "title": "Water the plants", "unit": "WEEK", "daysOfWeek": [1, 4], "dueDate": "2027-01-04" },
    { "title": "Pay rent", "unit": "MONTH", "monthlyDay": 1, "dueDate": "2027-02-01T09:00" },
    { "title": "Mum's birthday", "unit": "YEAR", "dueDate": "2027-04-12" }
  ]
}
```

### Dates

- `"2027-01-20"` is a date without a time: the task is due any time that day.
- `"2027-01-20T14:30"` is a date and time, in your phone's time zone.
- `"2027-01-20T14:30:00Z"` or `"2027-01-20T14:30:00+01:00"` is a date and time in another time zone.

Write a date in one of these forms exactly. Timety can't read "next Tuesday" or "20/01/2027".

### Task fields

Only `title` is needed. Leave out what you don't use.

| Field | What it is |
| --- | --- |
| `title` | The task's title. |
| `description` | Notes. |
| `dueDate` | When it's due, see [Dates](#dates). |
| `priority` | `LOW`, `MEDIUM`, `HIGH` or `VERY_HIGH`. |
| `size` | The effort: `SMALL`, `MEDIUM`, `LARGE` or `VERY_LARGE`. |
| `status` | `OPEN`, `DONE` or `WONT_DO`. Open if left out. |
| `completedAt` | When a done task was done, as a date and time. |
| `reminders` | A list of dates and times to remind you at. |
| `subtasks` | The checklist: a list of titles, like `["Pack", "Label"]`. |
| `tags` | A list of tag names, like `["Work", "Home"]`. |
| `location` | A place, as text. |
| `id` | Optional, see [Items already in Timety](#items-already-in-timety). |

### Recurring task fields

`title` and `unit` are needed. Recurring tasks also take `description`, `priority`, `size`, `subtasks`, `tags`, `location` and `id`, as above.

| Field | What it is |
| --- | --- |
| `unit` | How it repeats: `DAY`, `WEEK`, `MONTH` or `YEAR`. |
| `interval` | How many units lie between rounds, like **Every** in the app. `2` with `WEEK` is every other week. 1 if left out. |
| `dueDate` | The first round, see [Dates](#dates). Today if left out. |
| `daysOfWeek` | For `WEEK`: the days, from 1 (Monday) to 7 (Sunday), like `[1, 4]`. |
| `monthlyDay` | For `MONTH` and `YEAR`: the day of the month, 1 to 31. |
| `monthlyMode` | For `MONTH`: `DAY_OF_MONTH` (the default), or `NTH_WEEKDAY` for a day such as the third Friday. |
| `monthlyOrdinal` | With `NTH_WEEKDAY`: which one, 1 to 4, or -1 for the last. |
| `monthlyWeekday` | With `NTH_WEEKDAY`: the weekday, 1 (Monday) to 7 (Sunday). |
| `endDay` | The last day it repeats on, like `"2027-12-31"`. |
| `reminderOffsetsMinutes` | Reminders, in minutes before it's due, like `[0, 60]`. |

See [Recurring tasks](recurring-tasks.md) for how these rules work in the app. A file can also be just a list, like `[{ "title": "…" }]`: it's read as a list of tasks.

## What gets skipped

Timety checks every item before adding anything, and the summary lists what it skips and why:

- **No title**: the item has no `title`.
- **Unreadable date in …**: a date isn't in one of the forms under [Dates](#dates).
- **Unknown value in …**: a value isn't one Timety knows, like `"priority": "urgent"`, or a recurring task has no `unit`.
- **Already in Timety** and **Looks like a task you already have**: see below.

Fix the file and add it again. The items that went in the first time are skipped, not added twice.

### Items already in Timety

- An item **with an `id`** is skipped if Timety already has an item with that id, for example when you add a Timety backup to the same phone it came from.
- An item **without an `id`** is skipped if Timety already has one with the same title and due date. For a recurring task, it's the same title and repeat (`unit` and `interval`). Capital letters and extra spaces don't count.

So adding the same file twice adds nothing the second time. The other side: two different tasks with the same title and due date count as one. Give one of them a different title if you need both.

## Convert another app's list

Most task apps can export your tasks, often as a CSV or JSON file. You can turn that into a file for Timety yourself, or ask an AI tool to do it. Give it the export and this page, or copy this prompt:

```text
Convert the attached task list into a JSON file for the Timety app.
The file is an object with a "tasks" list and a "recurringTasks" list.
Each task has a "title" and optionally "description", "dueDate", "priority"
(LOW, MEDIUM, HIGH, VERY_HIGH), "status" (OPEN, DONE, WONT_DO),
"subtasks" (a list of titles) and "tags" (a list of names).
Each recurring task has a "title", a "unit" (DAY, WEEK, MONTH, YEAR),
optionally "interval", "dueDate" for the first round, and "daysOfWeek"
(1 = Monday to 7 = Sunday) for weekly ones.
Dates are "YYYY-MM-DD" for a whole day or "YYYY-MM-DDTHH:MM" for a time.
Leave out anything the list doesn't have. Don't invent ids.
Reply with only the JSON.
```

Save the answer as a `.json` file on your phone, then add it as described above. Check the summary before you tap **Add**: an AI tool can misread dates or miss items.
