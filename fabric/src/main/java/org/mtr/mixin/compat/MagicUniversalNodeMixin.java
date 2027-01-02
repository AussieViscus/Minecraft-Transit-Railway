package org.mtr.mixin.compat;

import org.mtr.mod.data.SignalNodeConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Share node recognition between the client signal cache and server-side signal checks. */
@Pseudo
@Mixin(targets = "org.justnoone.jme.universal.BlockUniversalNode", remap = false)
public abstract class MagicUniversalNodeMixin implements SignalNodeConnection.UniversalNode {
}
