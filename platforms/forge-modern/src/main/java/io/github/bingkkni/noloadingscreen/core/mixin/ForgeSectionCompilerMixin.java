package io.github.bingkkni.noloadingscreen.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.bingkkni.noloadingscreen.core.PlaceholderWorld;
import io.github.bingkkni.noloadingscreen.core.WorldPreload;
import java.util.Collections;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelDataManager;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Forge's SectionCompiler#compile reads Minecraft#level on async chunk worker threads.
 * Outside placeholder bind/unbind scopes that field is null, which throws an NPE caught by
 * SectionRenderDispatcher#runTask without releasing the acquired SectionBufferBuilderPack,
 * permanently draining the global buffer pool until chunks stop rendering.
 */
@Mixin(SectionCompiler.class)
public abstract class ForgeSectionCompilerMixin {
	@WrapOperation(
		method = "compile",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/Minecraft;level:Lnet/minecraft/client/multiplayer/ClientLevel;",
			opcode = Opcodes.GETFIELD
		)
	)
	private @Nullable ClientLevel nls$resolveAsyncCompileLevel(
		final Minecraft minecraft, final Operation<ClientLevel> original
	) {
		ClientLevel live = original.call(minecraft);
		if (live != null) return live;
		ClientLevel placeholder = PlaceholderWorld.currentLevel();
		return placeholder != null ? placeholder : WorldPreload.promotingLevel();
	}

	@WrapOperation(
		method = "compile",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;getModelDataManager()Lnet/minecraftforge/client/model/data/ModelDataManager;"
		)
	)
	private @Nullable ModelDataManager nls$guardNullLevelModelData(
		final @Nullable ClientLevel level, final Operation<ModelDataManager> original
	) {
		return level != null ? original.call(level) : null;
	}

	@WrapOperation(
		method = "compile",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraftforge/client/model/data/ModelDataManager;getAt(Lnet/minecraft/core/SectionPos;)Ljava/util/Map;"
		)
	)
	private Map<BlockPos, ModelData> nls$fallbackEmptyModelData(
		final @Nullable ModelDataManager manager,
		final SectionPos sectionPos,
		final Operation<Map<BlockPos, ModelData>> original
	) {
		return manager != null ? original.call(manager, sectionPos) : Collections.emptyMap();
	}
}
