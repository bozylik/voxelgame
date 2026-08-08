package org.voxelgame;

/**
 * Общие константы симуляции, одинаковые на клиенте и сервере.
 * Единый источник истины для тикрейта — гарантирует синхронный ритм сторон.
 */
public final class Simulation {
    /** Частота тиков симуляции (Гц). */
    public static final int TICK_RATE = 20;
    /** Длительность одного тика (с). */
    public static final float TICK_DURATION = 1f / TICK_RATE;

    private Simulation() {}
}