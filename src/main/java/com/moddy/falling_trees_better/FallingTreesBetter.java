package com.moddy.falling_trees_better;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.Queue;
import java.util.Set;

public class FallingTreesBetter implements ModInitializer {
	@Override
	public void onInitialize() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level.isClientSide() || player.isShiftKeyDown()) return;
			if (!state.is(BlockTags.LOGS)) return;

			ItemStack axe = player.getMainHandItem();
			if (!axe.is(ItemTags.AXES)) return;

			if (level instanceof ServerLevel serverLevel) {
				chopTreeAndLeaves(serverLevel, pos, player, axe);
			}
		});
	}

	private void chopTreeAndLeaves(ServerLevel level, BlockPos origin, Player player, ItemStack axe) {
		// 1. Escanear todos los troncos conectados del árbol completo
		Set<BlockPos> logsToBreak = new HashSet<>();
		Queue<BlockPos> logQueue = new LinkedList<>();

		logQueue.add(origin);
		logsToBreak.add(origin);

		// Límite de seguridad alto (4096 troncos) para soportar árboles gigantes sin colgar el servidor
		int safetyLimit = 4096;

		while (!logQueue.isEmpty() && logsToBreak.size() < safetyLimit) {
			BlockPos current = logQueue.poll();

			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = 0; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos neighbor = current.offset(dx, dy, dz);
						if (logsToBreak.contains(neighbor)) continue;

						if (level.getBlockState(neighbor).is(BlockTags.LOGS)) {
							logsToBreak.add(neighbor);
							logQueue.add(neighbor);
						}
					}
				}
			}
		}

		//Quitamos el bloque origen porque ya fue roto por el jugador al disparar el evento
		logsToBreak.remove(origin);
		if (logsToBreak.isEmpty()) return;

		// 2. Comprobar si la durabilidad del hacha alcanza para todos los troncos restantes
		if (!player.getAbilities().instabuild && axe.isDamageableItem()) {
			int remainingDurability = axe.getMaxDamage() - axe.getDamageValue();
			if (remainingDurability < logsToBreak.size()) {
				// No alcanza la durabilidad: no activar talado completo
				return;
			}
		}

		// 3. Romper todos los troncos y descontar durabilidad
		for (BlockPos logPos : logsToBreak) {
			level.destroyBlock(logPos, true, player);
			axe.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
		}

		// 4. Recolectar y romper las hojas conectadas alrededor de todos los troncos
		Set<BlockPos> allTreeLogs = new HashSet<>(logsToBreak);
		allTreeLogs.add(origin);
		breakConnectedLeaves(level, allTreeLogs, player);
	}

	private void breakConnectedLeaves(ServerLevel level, Set<BlockPos> treeLogs, Player player) {
		Set<BlockPos> leavesToBreak = new HashSet<>();
		Queue<BlockPos> leafQueue = new LinkedList<>();

		// Buscar hojas naturales adyacentes a cualquier tronco del árbol
		for (BlockPos logPos : treeLogs) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos neighbor = logPos.offset(dx, dy, dz);
						if (leavesToBreak.contains(neighbor)) continue;

						BlockState state = level.getBlockState(neighbor);
						if (isNaturalLeaf(state)) {
							leavesToBreak.add(neighbor);
							leafQueue.add(neighbor);
						}
					}
				}
			}
		}

		// Expandir hacia las hojas conectadas a esas primeras hojas (hasta 5 bloques de distancia de algún tronco)
		while (!leafQueue.isEmpty()) {
			BlockPos current = leafQueue.poll();

			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos neighbor = current.offset(dx, dy, dz);
						if (leavesToBreak.contains(neighbor)) continue;

						BlockState state = level.getBlockState(neighbor);
						if (isNaturalLeaf(state) && isNearAnyLog(neighbor, treeLogs, 5)) {
							leavesToBreak.add(neighbor);
							leafQueue.add(neighbor);
						}
					}
				}
			}
		}

		// Romper todas las hojas detectadas (sueltan brotes, manzanas y palos normalmente)
		for (BlockPos leafPos : leavesToBreak) {
			level.destroyBlock(leafPos, true, player);
		}
	}

	private boolean isNaturalLeaf(BlockState state) {
		if (!state.is(BlockTags.LEAVES)) return false;
		// Evita destruir hojas colocadas manualmente por jugadores
		if (state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT)) {
			return false;
		}
		return true;
	}

	private boolean isNearAnyLog(BlockPos pos, Set<BlockPos> logs, int maxDist) {
		for (BlockPos log : logs) {
			if (Math.abs(pos.getX() - log.getX()) <= maxDist
					&& Math.abs(pos.getY() - log.getY()) <= maxDist
					&& Math.abs(pos.getZ() - log.getZ()) <= maxDist) {
				return true;
			}
		}
		return false;
	}
}