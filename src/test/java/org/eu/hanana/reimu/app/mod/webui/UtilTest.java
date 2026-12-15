package org.eu.hanana.reimu.app.mod.webui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Util 的查询串解析是纯静态逻辑，不碰 netty / WebUi 运行时，最适合作为第一层测试。
 */
@DisplayName("Util 查询串解析")
class UtilTest {

    @Test
    @DisplayName("单参数：从 uri 里取出 action")
    void singleParam() {
        String uri = "/data/settings/wa/config.json?action=get";
        assertEquals("get", Util.getQueryParam(uri, "action"));
    }

    @Test
    @DisplayName("多参数：与顺序无关，全部解析")
    void multiParams() {
        String uri = "/data/settings/wa/config.json?id=mymod&class=org.foo.Bar&action=default";
        Map<String, String> p = Util.getQueryParams(uri);
        assertEquals(3, p.size());
        assertEquals("mymod", p.get("id"));
        assertEquals("org.foo.Bar", p.get("class"));
        assertEquals("default", p.get("action"));
    }

    @Test
    @DisplayName("URL 编码：中文与空格要解码")
    void urlEncoded() {
        String uri = "/x?name=%E5%AD%A4%E8%88%9F&q=hello%20world";
        assertEquals("孤舟", Util.getQueryParam(uri, "name"));
        assertEquals("hello world", Util.getQueryParam(uri, "q"));
    }

    @Test
    @DisplayName("没有查询串：返回空 map，取值返回 null")
    void noQueryString() {
        Map<String, String> p = Util.getQueryParams("/data/settings/wa/config.json");
        assertTrue(p.isEmpty());
        assertNull(Util.getQueryParam("/data/settings/wa/config.json", "action"));
    }

    @Test
    @DisplayName("空值参数 a= 解析为 null 空串")
    void emptyValue() {
        // "a=".split("=") 在 Java 里会丢掉尾部空串，得到 ["a"]，length != 2 → 整条被丢弃
        assertNull(Util.getQueryParam("/x?a=", "a"));
    }

    @Test
    @DisplayName("已知限制：值里带 = 会被整条丢弃")
    void valueWithEqualsIsDropped() {
        // parseQueryParams 用 split("=") 后要求 length == 2，
        // 所以 a=b=c 这种（base64、json、url 里很常见）会被直接扔掉。
        // 这里把这个行为钉住，避免以后改动时以为它是正常的。
        Map<String, String> p = Util.parseQueryParamsFlat("a=b=c&ok=1");
        assertEquals(1, p.size(), "带 = 的值应当被丢弃");
        assertEquals("1", p.get("ok"));
        assertNull(p.get("a"));
    }

    @Test
    @DisplayName("已知限制：没有 = 的参数被忽略")
    void keyWithoutValueIsDropped() {
        Map<String, String> p = Util.parseQueryParamsFlat("flag&action=get");
        assertEquals(1, p.size());
        assertNull(p.get("flag"));
        assertEquals("get", p.get("action"));
    }
}
