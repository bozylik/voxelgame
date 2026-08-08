package org.voxelgame.player;

/**
 * Чистые данные игрока. Никакого jME3.
 * Сериализуется по сети, используется и клиентом, и сервером.
 */
public class PlayerState {

    // Позиция (центр хитбокса)
    private float x, y, z;

    // Скорости
    private float vx, vy, vz;

    // Направление взгляда (для расчёта camDir на сервере)
    private float yaw, pitch;

    // Статусы
    private boolean onGround;
    private short hp;

    // Параметры хитбокса (константы, но хранятся здесь для сериализации)
    private final float halfHeight = 0.9f;
    private final float radius = 0.3f;
    private final float walkSpeed = 4.317f;
    private final float jumpForce = 8.5f;

    public PlayerState() {
        this.hp = 100;
    }

    // ─── Позиция ───────────────────────────────────────────────

    public float getX() { return x; }
    public float getY() { return y; }
    public float getZ() { return z; }

    public void setPosition(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public void move(float dx, float dy, float dz) {
        this.x += dx;
        this.y += dy;
        this.z += dz;
    }

    // ─── Скорости ──────────────────────────────────────────────

    public float getVx() { return vx; }
    public float getVy() { return vy; }
    public float getVz() { return vz; }

    public void setVelocity(float vx, float vy, float vz) {
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
    }

    public void setVy(float vy) { this.vy = vy; }

    // ─── Взгляд ────────────────────────────────────────────────

    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }

    public void setLook(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    // ─── Статусы ───────────────────────────────────────────────

    public boolean isOnGround() { return onGround; }
    public void setOnGround(boolean onGround) { this.onGround = onGround; }

    public short getHp() { return hp; }
    public void setHp(short hp) { this.hp = hp; }

    // ─── Параметры ─────────────────────────────────────────────

    public float getHalfHeight() { return halfHeight; }
    public float getRadius() { return radius; }
    public float getWalkSpeed() { return walkSpeed; }
    public float getJumpForce() { return jumpForce; }

    // ─── Копирование (для reconciliation) ──────────────────────

    public void copyFrom(PlayerState other) {
        this.x = other.x;
        this.y = other.y;
        this.z = other.z;
        this.vx = other.vx;
        this.vy = other.vy;
        this.vz = other.vz;
        this.yaw = other.yaw;
        this.pitch = other.pitch;
        this.onGround = other.onGround;
        this.hp = other.hp;
    }
}