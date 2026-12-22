package io.github.yanney.photostudio.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

import java.util.Map;

/** Fait croire au jeu qu'une construction est un petit monde : ses blocs se cachent, s'ombrent et se colorent entre eux. */
final class Miniature implements BlockAndTintGetter {
    private final Map<BlockPos, BlockState> blocks;
    private final int height;
    private ClientLevel level;
    private BlockPos here = BlockPos.ZERO;
    private int block, sky;

    Miniature(Map<BlockPos, BlockState> blocks, int height) {
        this.blocks = blocks;
        this.height = height;
    }

    /** @param light lumière de l'endroit où la construction est posée, la même partout */
    Miniature at(ClientLevel level, BlockPos here, int light) {
        this.level = level;
        this.here = here;
        block = light >> 4 & 15;
        sky = light >> 20 & 15;
        return this;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public float getShade(Direction side, boolean shaded) {
        return level.getShade(side, shaded);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return layer == LightLayer.SKY ? sky : block;
    }

    /** L'herbe et l'eau prennent la couleur du lieu où on les pose. */
    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return level.getBlockTint(here, resolver);
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public int getMinBuildHeight() {
        return 0;
    }
}
