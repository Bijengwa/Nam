# Import from Excel or CSV

History → Your data → **Import from Excel or CSV**. The app shows what it found and adds it only after a yes.
Nothing already in the app is removed or replaced.

## Excel (.xlsx)
Sheets are found by name (not case sensitive). Any other sheet (Calendar, Coming up, How to ...) is ignored.
The first row of each sheet is the header, the same as the CSV exports.

| Sheet | Columns | Needed |
|---|---|---|
| `Periods` | `start,end,length_days,cycle_length_days,still_on` | `start`. Without `end` the app uses `length_days` (or the usual length). `still_on` = yes for a period that is still going. |
| `Intimacy` | `date,time,utc_offset,datetime_iso8601,epoch_ms,protection,pulled_out,she_took,she_took_details,fertile_window_estimate,note,night_date,nth_in_night,times_that_night` | `date` and `time`. `protection` = Protected / Unprotected, `pulled_out` = Yes / No / Not applicable, `she_took` = None / Daily pill / Emergency pill / Other (text in `she_took_details`). The rest is optional. Same date and time as an entry already there = skipped. |
| `Habits` | `date,period_day,flow,mood,symptoms,sleep,alcohol,exercise,note` | `date`. Choices as in the app (flow Spotting/Light/Medium/Heavy, mood Happy/Calm/Sad/Angry/Anxious/Moody, sleep `Under 5 h`/`5–6 h`/`7–8 h`/`9+ h`, alcohol None/`1–2 drinks`/`3+ drinks`, exercise None/Light/Moderate/Intense, symptoms separated by `;`). Only blanks are filled in; existing values are kept. `period_day` is ignored: put period days on the Periods sheet. |

Dates may be real Excel dates or `yyyy-mm-dd` text. Times may be real Excel times or `HH:mm` text.
A date cell that also holds a time can stand in for the `time` column.

## CSV
`periods.csv`, `intimacy.csv` or `habits.csv` from Export; the header row says which one it is.
