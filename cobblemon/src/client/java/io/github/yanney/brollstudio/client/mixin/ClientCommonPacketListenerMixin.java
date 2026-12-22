package io.github.yanney.brollstudio.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.yanney.brollstudio.client.ReplayRepair;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientCommonPacketListenerMixin {
    @WrapMethod(method = "handleCustomPayload(Lnet/minecraft/network/protocol/common/ClientboundCustomPayloadPacket;)V")
    private void brollstudio$inOrder(ClientboundCustomPayloadPacket packet, Operation<Void> original) {
        ReplayRepair.inOrder(() -> original.call(packet));
    }
}
