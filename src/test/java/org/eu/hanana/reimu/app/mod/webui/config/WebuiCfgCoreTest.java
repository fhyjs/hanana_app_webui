package org.eu.hanana.reimu.app.mod.webui.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 配置类是静态字段 + 两个运行时注解，不依赖 WebUi 服务器，可以直接断言。
 */
@DisplayName("WebuiCfgCore 配置默认值与注解")
class WebuiCfgCoreTest {

    @Test
    @DisplayName("默认端口 5160")
    void defaultPort() {
        assertEquals(5160, WebuiCfgCore.Config.port);
    }

    @Test
    @DisplayName("会话过期默认 10800 秒")
    void defaultSessionExpire() {
        assertEquals(10800L, WebuiCfgCore.Config.session_expire_second);
    }

    @Test
    @DisplayName("@HasName 是 RUNTIME，能读到中文名")
    void hasNameIsRuntime() {
        HasName n = WebuiCfgCore.Config.class.getAnnotation(HasName.class);
        assertNotNull(n, "Config 上应当有 @HasName");
        assertEquals("控制台设置", n.value());
    }

    @Test
    @DisplayName("@SaveProcessor 指向 Saver，且 Saver 可实例化并返回提示")
    void saveProcessorWiring() throws Exception {
        SaveProcessor sp = WebuiCfgCore.Config.class.getAnnotation(SaveProcessor.class);
        assertNotNull(sp, "Config 上应当有 @SaveProcessor");
        assertEquals(WebuiCfgCore.Config.Saver.class, sp.value());

        IConfigSaver saver = sp.value().getConstructor().newInstance();
        assertEquals("端口修改需要重启", saver.save());
    }
}
