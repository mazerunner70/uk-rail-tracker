# Personas — Release 0.5 "Stations & boards"

Priority order: 1 Alex, 2 Sam, 3 Dev. Alex and Sam use the Android app on a phone, usually standing or walking, often with one hand free. Dev builds and maintains it.

## P1 Alex, the walk-up traveller (priority 1)

| Field | Detail |
|---|---|
| Role | Occasional rail traveller. Opens the app at or near a station and wants the next train now. |
| Goals | See the right station at once. See the next few trains with platform, booked and expected time, and whether each is on time, late or cancelled. Trust that what is on screen is current. |
| Pain points | Ticket-shop chrome and adverts before the answer. Platform hidden behind a tap. Cancelled trains that vanish. A blank screen on a weak signal. Not knowing how old the data is. An empty board with no explanation (only about 7% of stations have timetable data). |
| Context | Outdoors or on a concourse, in bright light, glancing for a few seconds, one hand free (thumb reach, glare, large text). Patchy signal. Sometimes uses TalkBack. Often opens a station outside West Midlands Trains coverage. |
| Stories | Epics 1, 2 and 4, plus the 10-row board and "Show more" from Epic 3. |

## P2 Sam, the regular commuter (priority 2)

| Field | Detail |
|---|---|
| Role | Takes the same few journeys every week. Has favourite stations. |
| Goals | See trains heading toward home or work from where Sam is standing. Check arrivals to meet someone. Look back at trains that already left and a late train that is still running just after midnight. |
| Pain points | Scrolling past trains that go the wrong way. Not being able to tell whether a train that left a minute ago was missed or cancelled. |
| Context | Same as Alex, but knows the stations and uses the pin star and filters. |
| Stories | Epic 3: modes, filters, `Calling at…`, the earlier strip, pinning, `Toward ★` and expanding rows. |

## P3 Dev, the maintainer (priority 3)

| Field | Detail |
|---|---|
| Role | The one developer who keeps the server, web screen, station catalogue, build and CI working. Works alone, one session at a time. |
| Goals | Server and phone agree on what a board is. Changes are safe to merge. Load times can be measured. The three station lists cannot drift apart. |
| Pain points | Copies of the same board logic in three places. Whole-day payloads. No type-check for the web app. No CI. Timings that cannot be measured. |
| Context | Local Docker and the existing AWS stack. Trunk-based, squash-merged pull requests. |
| Stories | Epic 5, written as Jira Tasks under the Jira ways of working because they are backend or invisible work. |

## Relationships

- Alex and Sam share the board. Sam's extra needs (favourites, `Calling at…`, arrivals, earlier strip) sit on top of Alex's needs, never in front of them.
- Dev's Tasks block the Stories they enable. For example the server window Task blocks the earlier strip and Show more.
