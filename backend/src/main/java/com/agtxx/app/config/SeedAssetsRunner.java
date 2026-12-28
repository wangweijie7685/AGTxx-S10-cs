package com.agtxx.app.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 种子附件落盘：V3 里 5 条历史附件记录的 stored_path 是 @seed/<文件名>，
 * 启动时把对应的真实样例文件（合法 png/jpg/pdf/zip 魔数）写到 <upload-dir>/seed/ 下，保证演示时下载点得开。
 * 幂等：文件已存在则跳过。
 */
@Component
public class SeedAssetsRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedAssetsRunner.class);

    /** 1x1 透明 PNG */
    private static final byte[] PNG_1X1 = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");
    /** 最小合法 JPEG（1x1 灰色） */
    private static final byte[] JPG_1X1 = Base64.getDecoder().decode(
            "/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwcJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAACf/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AVN//2Q==");

    private final String uploadDir;

    public SeedAssetsRunner(@Value("${app.upload-dir}") String uploadDir) {
        this.uploadDir = uploadDir;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize().resolve("seed");
            Files.createDirectories(dir);
            write(dir, "screenshot-2003.png", PNG_1X1);
            write(dir, "damaged-item-2078.jpg", JPG_1X1);
            write(dir, "invoice-2017.pdf", pdf("电子发票（演示样例） invoice-2017"));
            write(dir, "repair-report-2105.pdf", pdf("维修检测报告（演示样例） repair-report-2105"));
            write(dir, "client-logs-2042.zip", zip());
        } catch (Exception e) {
            log.warn("seed assets skipped: {}", e.toString());
        }
    }

    private void write(Path dir, String name, byte[] data) throws Exception {
        Path f = dir.resolve(name);
        if (Files.exists(f) && Files.size(f) > 0) {
            return;
        }
        Files.write(f, data);
    }

    private byte[] pdf(String text) {
        String body = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
                + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
                + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 80]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj\n"
                + "4 0 obj<</Length 60>>stream\nBT /F1 10 Tf 10 40 Td (seed sample) Tj ET\nendstream endobj\n"
                + "5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\n"
                + "trailer<</Root 1 0 R>>\n%%EOF\n";
        return body.getBytes(StandardCharsets.ISO_8859_1);
    }

    private byte[] zip() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.putNextEntry(new ZipEntry("client.log"));
            zos.write("2026-12-25 20:01:02 ERROR websocket closed code=1006\n".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return bos.toByteArray();
    }
}
