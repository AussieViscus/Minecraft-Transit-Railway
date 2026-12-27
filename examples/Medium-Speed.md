# Medium speed when the next signal is at stop

Use the brush to set a speed for **one rail in one direction**. This setting starts off and works without a copied junction.

```text
       One signal block
       ┌──────────────┐
       C────X────Y────D────E────F   →
                 └────┘
             Brushed rail
```

Suppose C→X, X→Y and Y→D all share a signal colour. You want trains to reach 40 km/h at Y when D is at stop.

1. Click rail node **D** with the brush while looking back towards **Y**.
2. Open **Approach & medium speeds…** and select **Medium speed**. Check the direction at the top reads **Y → D**.
3. Under **Next signal at stop**, enter a whole number from 1 up to the rail limit. The suggested value is 40 km/h, or the rail limit if lower. Choose **Save speed** to enable it.

ATO looks ahead along the train’s route and brakes in time for Y when there is enough room. The posted limit on X→Y stays unchanged. If D clears before the front reaches Y, the train can accelerate again. If D is still at stop as the train enters Y→D, the limit holds for that rail even if D clears a moment later.

When the front leaves Y→D, the train can accelerate immediately if the route is clear. If D stays at stop, the train still stops there. Manual drivers see the posted limit on the speedometer and can exceed it. Train maximums and stop protection still apply.

**Each rail is independent.** If you set the limit on X→Y instead, the train still checks D but releases that limit at Y. To restrict several rails, set each one separately. The train checks the signal again on entry to each configured rail. Physical and [junction approach](Approach-Speeds.md) limits continue to apply until the rear clears the rail. The lowest applicable limit wins.

To turn the setting off, brush the same rail in the same direction and select **Disable** on the **Medium speed** tab. Edits affect subsequent entries. A train already holding a limit keeps it until its front leaves the rail.
