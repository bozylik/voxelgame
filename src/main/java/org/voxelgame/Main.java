package org.voxelgame;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.shadow.DirectionalLightShadowFilter;
import com.jme3.system.AppSettings;
import com.jme3.texture.Texture;
import org.voxelgame.world.WorldManager;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.ssao.SSAOFilter;
import com.jme3.light.PointLight;
import com.jme3.shadow.EdgeFilteringMode;

public class Main extends SimpleApplication {

    private WorldManager worldManager;
    private PointLight playerTorch;

    private DirectionalLight sun;
    private AmbientLight ambient;
    private float timeOfDay = 0f;

    public static void main(String[] args) {
        Main app = new Main();
        AppSettings appSettings = new AppSettings(true);
        appSettings.setVSync(false); // Синхронизируем с герцовкой монитора (обычно 60 или 144 Гц)
        appSettings.setFrameRate(-1);
        appSettings.setResolution(1920, 1080);
        app.setSettings(appSettings);
        app.start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setMoveSpeed(30f);
        viewPort.setBackgroundColor(new ColorRGBA(0.5f, 0.8f, 1f, 1f));

        // 1. Глобальное освещение (Солнце и Рассеянный свет)
        ambient = new AmbientLight();
        ambient.setColor(ColorRGBA.White.mult(0.3f)); // Делаем ambient чуть темнее, чтобы контраст был выше
        rootNode.addLight(ambient);

        sun = new DirectionalLight();
        sun.setDirection(new Vector3f(-1, -2, -3).normalizeLocal());
        sun.setColor(ColorRGBA.White.mult(0.8f));
        rootNode.addLight(sun);

        // (Тени от солнца, которые мы писали раньше, тоже можно оставить здесь)

        // 2. ФАКЕЛ ИГРОКА (PointLight)
        playerTorch = new PointLight();
        // Оранжевый теплый цвет, умноженный на 1.5 для яркости
        playerTorch.setColor(new ColorRGBA(1.0f, 0.7f, 0.3f, 1f).mult(1.5f));
        playerTorch.setRadius(15f); // Свет будет затухать через 15 блоков
        rootNode.addLight(playerTorch);

        // 3. МАГИЯ ВИДЕОКАРТЫ: SSAO (Затенение углов)
        // 3. МАГИЯ ВИДЕОКАРТЫ: Фильтры (SSAO и Тени)
        // 3. МАГИЯ ВИДЕОКАРТЫ: Оптимизированные Фильтры
        FilterPostProcessor fpp = new FilterPostProcessor(assetManager);

        // --- УЛЬТРА-БЫСТРЫЕ ВОКСЕЛЬНЫЕ ТЕНИ ---
        // 512 разрешение, 1 сплит (очень дешево для видеокарты)
        DirectionalLightShadowFilter dlsf = new DirectionalLightShadowFilter(assetManager, 512, 1);
        dlsf.setLight(sun);
        dlsf.setShadowIntensity(0.5f);
        // Жесткие пиксельные края теней (как в Minecraft)
        dlsf.setEdgeFilteringMode(EdgeFilteringMode.Nearest);
        // Не рисуем тени дальше 100 блоков от камеры
        dlsf.setShadowZExtend(100f);
        fpp.addFilter(dlsf);

        // --- SSAO (Оставляем для красоты пещер) ---
        SSAOFilter ssao = new SSAOFilter(12.94f, 43.92f, 0.33f, 0.61f);
        fpp.addFilter(ssao);

        viewPort.addProcessor(fpp);

        Texture terrainTex = assetManager.loadTexture("Textures/terrain.png");
        terrainTex.setMagFilter(Texture.MagFilter.Nearest);
        terrainTex.setMinFilter(Texture.MinFilter.NearestNoMipMaps);

        Material mat = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        mat.setTexture("DiffuseMap", terrainTex);
        mat.setBoolean("UseMaterialColors", true);
        mat.setColor("Ambient", ColorRGBA.White);
        mat.setColor("Diffuse", ColorRGBA.White);

        worldManager = new WorldManager(rootNode, mat);
        cam.setLocation(new Vector3f(0, 40, 0));
    }

    @Override
    public void simpleUpdate(float tpf) {
        // 1. Обновляем менеджер и позицию факела (твой старый код)
        worldManager.update(cam.getLocation());
        playerTorch.setPosition(cam.getLocation());

        // --- 2. ЦИКЛ ДНЯ И НОЧИ ---
        // tpf - это время между кадрами (обычно 0.016 сек).
        // Умножаем на 0.5f, чтобы день длился дольше.
        timeOfDay += tpf * 0.01f;

        // Math.sin дает нам плавную волну от -1.0 до 1.0.
        // Мы сдвигаем её, чтобы получить значения от 0.0 (Полночь) до 1.0 (Полдень).
        float sunIntensity = ((float) Math.sin(timeOfDay) + 1f) / 2f;

        // 3. Плавно меняем цвет неба (от темно-синего до дневного голубого)
        ColorRGBA nightSky = new ColorRGBA(0.01f, 0.01f, 0.05f, 1f);
        ColorRGBA daySky = new ColorRGBA(0.5f, 0.8f, 1f, 1f);

        ColorRGBA currentSky = new ColorRGBA();
        // Движок сам смешивает два цвета в нужной пропорции!
        currentSky.interpolateLocal(nightSky, daySky, sunIntensity);
        viewPort.setBackgroundColor(currentSky);

        // 4. Плавно убавляем яркость света
        // Днем солнце светит на 80%, ночью на 0%
        sun.setColor(ColorRGBA.White.mult(sunIntensity * 0.8f));

        // Ambient свет днем 30%, ночью оставляем 2%, чтобы не было абсолютной тьмы
        ambient.setColor(ColorRGBA.White.mult(sunIntensity * 0.3f + 0.02f));

        float sunY = (float) Math.sin(timeOfDay);
        float sunX = (float) Math.cos(timeOfDay);
        sun.setDirection(new Vector3f(sunX, -sunY, -1).normalizeLocal());
    }
}