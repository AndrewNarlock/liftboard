# src/components

Shared UI. Every component reads colors and spacing from the theme (`useTheme()`, docs/adr/0019) and
works with screen readers. Touch targets are at least 44 points.

| File | Role |
| --- | --- |
| `Screen.tsx` | The frame for every screen: safe areas, scrolling, keyboard avoidance, large title with actions, an optional fixed top bar and pull to refresh |
| `TabBar.tsx` | The bottom bar: Map, Feed, the round Log button, Inbox with the unread count, You |
| `SheetBar.tsx` | The top of a sheet: a centered title between text buttons such as Cancel and Done |
| `PrimaryButton.tsx` | Buttons: primary, secondary and danger, in two sizes, with an optional icon and a loading state |
| `IconButton.tsx` | A round button with one icon, a spoken label, and an optional count badge |
| `MenuButton.tsx` | A "More options" button that opens a short menu of secondary actions |
| `Icon.tsx` | The line icons from `assets/icons`, tinted with a theme color |
| `TextField.tsx` | Labelled text input with a hint or an error |
| `NumberStepper.tsx` | A large number with minus and plus buttons, for the weight and reps |
| `ChoiceGroup.tsx` | Options that behave as radio buttons: a segmented control for two or three short ones, chips otherwise |
| `WeightText.tsx` | A weight with a heavy number and a light unit, read as one piece of text |
| `BirthDateField.tsx` | Day, month and year boxes, giving `YYYY-MM-DD` |
| `FormMessage.tsx` | A message for the whole form (error or information) |
| `Avatar.tsx` | A round profile picture, or the first letter of the name |

`components.test.tsx` covers the parts that no screen test reaches, such as the tab bar.
