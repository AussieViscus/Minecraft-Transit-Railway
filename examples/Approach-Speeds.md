# Approach speeds at a junction

Use the brush to lower a rail’s speed only for trains taking a particular exit ahead. Existing track, signal colours and lamp settings can stay as they are.

```text
A ───────── B ───────── C ───────── D
                         ╲
                          ───────── F
```

For this example, keep A→B, B→C and C→D at 100 km/h and C→F at 40 km/h.

| Train path | A→B | B→C | Beyond C |
| --- | ---: | ---: | ---: |
| A→B→C→D | 100 | 100 | 100 km/h |
| A→B→C→F | 60 | 40 | 40 km/h |

1. **Copy the junction.** Brush C while looking back towards B. Check **Trains arrive from** shows B. Choose **Copy junction to brush**. If the exits are hard to tell apart, use **Names and labels…** to name them.
2. **Set B→C.** In the same rail editor, open **Approach & medium speeds…** and stay on **Approach speeds**. Use the arrows to select the exit towards F. Enter `40` and choose **Save speed**. Leave D at its default.
3. **Set A→B.** With the same brush, click B while looking towards A. Open **Approach & medium speeds…**, select F again, and save `60`. The rail direction at the top should read A→B and the linked junction should be C.

**Highlight** previews the selected exit when its track is loaded. You can use the same copied junction for signal aspects. Speed settings follow the physical exit, so changing signal colours or names leaves them intact.

## What the train does

The train must reach C via B and take the selected exit before its next stop or reversal. Each direction of an ordinary train rail can link to one junction, with a separate whole-number speed for each exit. A lower physical rail limit always wins.

ATO brakes ahead of the restriction when there is room. It keeps the lowest applicable speed until the rear clears that rail. Manual drivers see the limit on the speedometer and can exceed it. The train’s existing maximum and stop protection still apply.

Edits apply to running trains. Regenerate depot paths if you want the timetable to reflect the new journey times immediately.

## Remove or change a link

Brush the same rail in the same direction. Select the exit and choose **Reset exit** to restore the normal rail speed. You can also reset a removed exit. Once you reset the last saved exit, the rail is free to use a different junction from the brush.

The separate [Medium speed](Medium-Speed.md) tab sets a limit for one rail when the next signal is at stop. You can use both settings on the same rail.
