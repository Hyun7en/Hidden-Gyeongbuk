package com.hiddengyeongbuk.backend.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/** 지역 대표 사진을 넣고 바꾸는 V9와 V10. 표는 두 파일이 쓰는 칸만 만들어 H2의 MySQL 모드로 돌린다. */
class RegionImageMigrationTest {

    private static final String PREFIX = "https://tong.visitkorea.or.kr/cms/resource/";

    /** V2가 넣는 15곳의 시군구 코드. */
    private static final String[] CODES = {
        "170", "210", "920", "760", "750", "730", "820", "230",
        "840", "830", "770", "930", "940", "280", "250"
    };

    private Connection db;

    @BeforeEach
    void createRegions() throws Exception {
        db = DriverManager.getConnection("jdbc:h2:mem:region_image;MODE=MySQL");
        try (Statement sql = db.createStatement()) {
            sql.execute("CREATE TABLE region (ldong_regn_cd VARCHAR(2), ldong_signgu_cd VARCHAR(3), lng DECIMAL(10,7))");
            for (String code : CODES) {
                sql.execute("INSERT INTO region (ldong_regn_cd, ldong_signgu_cd) VALUES ('47', '" + code + "')");
            }
        }
        migrate("V9__region_image.sql");
    }

    /** 연결을 닫으면 메모리 DB도 사라진다. */
    @AfterEach
    void close() throws Exception {
        db.close();
    }

    @Test
    void 지역_15곳에_모두_서로_다른_사진이_들어간다() throws Exception {
        migrate("V10__replace_region_images.sql");

        Map<String, String> images = images();
        assertThat(images).hasSize(CODES.length);
        assertThat(images.values())
                .doesNotHaveDuplicates()
                .allSatisfy(url -> assertThat(url).matches("https://.+/cms/resource/\\d{2}/\\d+_image2_1\\.(?i:jpg|png|bmp)"));
    }

    @Test
    void V10은_경북의_영덕과_상주만_바꾼다() throws Exception {
        try (Statement sql = db.createStatement()) {
            sql.execute("INSERT INTO region VALUES ('48', '250', NULL, 'other')"); // 시군구 코드만 같은 다른 시도
        }
        Map<String, String> expected = images();
        expected.put("47-770", PREFIX + "96/4270696_image2_1.jpg");
        expected.put("47-250", PREFIX + "10/4167710_image2_1.jpg");

        migrate("V10__replace_region_images.sql");

        assertThat(images()).isEqualTo(expected);
    }

    private void migrate(String file) {
        ScriptUtils.executeSqlScript(db, new ClassPathResource("db/migration/" + file));
    }

    private Map<String, String> images() throws Exception {
        Map<String, String> images = new HashMap<>();
        try (Statement sql = db.createStatement();
                ResultSet rows = sql.executeQuery("SELECT ldong_regn_cd, ldong_signgu_cd, image_url FROM region")) {
            while (rows.next()) {
                images.put(rows.getString(1) + "-" + rows.getString(2), rows.getString(3));
            }
        }
        return images;
    }
}
