package com.valkaw.client.mixin;

import java.util.ArrayList;
import java.util.List;
import com.valkaw.client.keybinds.Keybinds;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@link Options} builds its {@code keyMappings} array as a literal list of the
 * vanilla bindings, so the client's own bindings (created earlier in the client
 * initialiser) never reach Options > Controls. Appending them once Options exists
 * puts them in the screen, in {@code options.txt}, and under their own category.
 */
@Mixin(Options.class)
public abstract class OptionsKeybindsMixin {
	@Shadow
	@Final
	@Mutable
	private KeyMapping[] keyMappings;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void valkaw$addKeyMappings(CallbackInfo ci) {
		List<KeyMapping> extra = Keybinds.registered();
		if (extra.isEmpty()) {
			return;
		}
		List<KeyMapping> merged = new ArrayList<>(this.keyMappings.length + extra.size());
		for (KeyMapping mapping : this.keyMappings) {
			merged.add(mapping);
		}
		for (KeyMapping mapping : extra) {
			boolean known = false;
			for (KeyMapping existing : merged) {
				if (existing.getName().equals(mapping.getName())) {
					known = true;
					break;
				}
			}
			if (!known) {
				merged.add(mapping);
			}
		}
		this.keyMappings = merged.toArray(new KeyMapping[0]);
	}
}
