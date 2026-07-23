module org.voxelgame.client {
    requires org.voxelgame.common;
    requires org.jmonkeyengine.jme3.core;
    requires org.jmonkeyengine.jme3.desktop;
    requires org.jmonkeyengine.jme3.lwjgl3;
    requires org.slf4j;
    
    // Open packages for reflection (JME needs this)
    opens org.voxelgame.player to org.jmonkeyengine.jme3.core;
    opens org.voxelgame.world to org.jmonkeyengine.jme3.core;
}
