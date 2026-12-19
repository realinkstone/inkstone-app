# Notifications

Settings, Notifications (the Flutter "Push Notifications" hub row, its own hub group after Privacy). Two local reading reminders and
the state of push notifications. Push needs a server this build does not have, so the Status card says "Not Set Up Yet" and the
Push switch stays off, as in Flutter.

## Pieces

| Piece | Where | What it holds |
| --- | --- | --- |
| `ReminderPlanner` | `core/model/reminders` | pure rules: week starts Sunday, straight line to the target, behind never on Sunday, `upcoming` plan for 14 days |
| `ReminderPreferences` | `core/preferences` | streak on/off, weekly goal on/off, chapters per week (1 to 50, default 7); device local |
| `NotificationsViewModel`, `NotificationsPlatform` | `feature/settings/notifications` | the page; permission, system settings, background guide, reschedule |
| `ReminderPlans`, `ScheduledReminder` | `feature/settings/notifications` | the plan as dated notifications (year, month, day, 20:00); changes with settings and history |
| `ReminderWorker`, `ReminderScheduling`, `ReminderNotifier`, `AndroidNotificationsPlatform` | `androidApp/.../reminders` | WorkManager daily jobs, channels, permission bridge |
| `NotificationsPlatformBridge`, `NotificationsDelegate`, `SwiftNotifications` | `shared/appleMain`, `apple/.../Settings/Notifications` | Swift supplies the permission and schedules `UNNotificationRequest`s |

## Rules

- Streak reminder, 20:00: only if nothing was read that day. Weekly goal reminder, 20:00: only if the week's pace is behind the
  straight line (`floor(target * (daysIntoWeek + 1) / 7)`); a chapter counts as completed at 90 percent.
- Turning a reminder on asks for the notification permission first. A refusal leaves the switch off and says so.
- Android checks the condition when the job fires (a periodic 24 hour job starting at the next 20:00, inexact so no exact alarm
  permission; a switch turned on after 20:00 gets one catch up check a minute later). The page offers the dontkillmyapp guide
  for the phone maker.
- Apple cannot run code at 20:00, so it schedules one shot notifications for the next 14 days and plans again when a setting or
  the history changes and when the app comes to the front. Reading today takes today's streak reminder back. All ids start with
  `reminder.`, so a plan replaces only its own.
- The words are the Flutter words (not localized yet).

## Not done

- Push notifications (needs the server and a Firebase project; owner side).
- The notification tap opens the app only; no deep link.
- Foreground presentation on Apple (the system shows nothing while the app is open).
