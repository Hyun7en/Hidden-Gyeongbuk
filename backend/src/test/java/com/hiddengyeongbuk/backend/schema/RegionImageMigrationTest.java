package com.hiddengyeongbuk.backend.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/** V9가 15개 지역 모두에 서로 다른 사진을 넣는지. 표는 V9가 쓰는 칸만 만들어 H2의 MySQL 모드로 돌린다. */
class RegionImageMigrationTest {

    /** V2가 넣는 15곳의 시군구 코드. */
    private static final String[] CODES = {
        "170", "210", "920", "760", "750", "730", "820", "230",
        "840", "830", "770", "930", "940", "280", "250"
    };

    @Test
    void 지역_15곳에_모두_사진이_들어간다() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:h2:mem:region_image;MODE=MySQL");
                Statement sql = db.createStatement()) {
            sql.execute("CREATE TABLE region (ldong_regn_cd VARCHAR(2), ldong_signgu_cd VARCHAR(3), lng DECIMAL(10,7))");
            for (String code : CODES) {
                sql.execute("INSERT INTO region (ldong_regn_cd, ldong_signgu_cd) VALUES ('47', '" + code + "')");
            }

            ScriptUtils.executeSqlScript(db, new ClassPathResource("db/migration/V9__region_image.sql"));

            Set<String> images = new HashSet<>();
            try (ResultSet rows = sql.executeQuery("SELECT image_url FROM region")) {
                while (rows.next()) {
                    assertThat(rows.getString(1)).matches("https://.+/cms/resource/\\d{2}/\\d+_image2_1\\.(?i:jpg|png|bmp)");
                    images.add(rows.getString(1));
                }
            }
            assertThat(images).hasSize(CODES.length);
        }
    }
}
