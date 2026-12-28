package com.agtxx.app.module.session.controller;

import com.agtxx.app.common.Result;
import com.agtxx.app.security.FixSwitch;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 前端读取当前运行版本（vuln / fixed）与 6 个修复开关状态，用于决定 V3 的渲染方式等 */
@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final FixSwitch fix;

    public MetaController(FixSwitch fix) {
        this.fix = fix;
    }

    @GetMapping
    public Result<Map<String, Object>> meta() {
        Map<String, Object> flags = new LinkedHashMap<>();
        for (String k : new String[]{"V1", "V2", "V3", "V4", "V5", "V6"}) {
            flags.put(k, fix.on(k));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profile", fix.on("V1") ? "fixed" : "vuln");
        out.put("fix", flags);
        return Result.ok(out);
    }
}
