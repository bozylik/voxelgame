package org.voxelgame.player;

/**
 * Снимок ввода за один кадр.
 * Хранит уже готовые векторы направления (без привязки к Camera).
 */
public class InputCommand {

    public int sequenceId;

    // Клавиши
    public boolean forward;
    public boolean backward;
    public boolean left;
    public boolean right;
    public boolean jump;

    // Горизонтальное направление камеры (уже спроецировано на XZ, нормализовано)
    public float camDirX, camDirZ;    // «вперёд» камеры
    public float camLeftX, camLeftZ;  // «влево» камеры

    // Дельта времени
    public float tpf;

    public InputCommand() {}
}