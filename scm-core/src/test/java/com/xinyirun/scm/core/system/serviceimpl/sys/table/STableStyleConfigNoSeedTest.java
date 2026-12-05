package com.xinyirun.scm.core.system.serviceimpl.sys.table;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 后端不许持有预设取值的机械守卫：外观预设相关源码里不得出现出厂三套的名称与配色常量。
 *
 * <p>名称与配色只在浏览器端定义，后端只搬运用户提交的整包 JSON，因此这里按字面匹配，
 * 出现任意一条即失败。
 */
class STableStyleConfigNoSeedTest {

    private static final String[] FORBIDDEN = {"现代极简", "经典 ERP 网格", "高密度看板", "#f1f5f9"};

    @Test
    void 外观预设相关源码不含出厂名称与配色常量() throws IOException {
        // scm-core 的上级目录是后端根，按三个模块扫 sys/table 下的主源码
        Path backendRoot = Paths.get("").toAbsolutePath().getParent();
        String[] modules = {"scm-core", "scm-bean", "scm-controller"};
        List<String> hits = new ArrayList<>();
        for (String module : modules) {
            Path javaRoot = backendRoot.resolve(module).resolve("src/main/java");
            if (!Files.isDirectory(javaRoot)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(javaRoot)) {
                files.filter(Files::isRegularFile)
                        .filter(p -> p.toString().replace('\\', '/').contains("/sys/table/"))
                        .filter(p -> p.toString().endsWith(".java"))
                        .forEach(p -> {
                            try {
                                String text = Files.readString(p, StandardCharsets.UTF_8);
                                for (String forbidden : FORBIDDEN) {
                                    if (text.contains(forbidden)) {
                                        hits.add(backendRoot.relativize(p) + " 含 " + forbidden);
                                    }
                                }
                            } catch (IOException ignored) {
                                // 单个文件读不到不影响守卫，跳过即可
                            }
                        });
            }
        }
        assertTrue(hits.isEmpty(), "发现出厂预设取值残留：\n" + String.join("\n", hits));
    }
}
