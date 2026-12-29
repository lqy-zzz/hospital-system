package com.smarthis;

import static org.assertj.core.api.Assertions.assertThat;

import com.smarthis.common.TeamInitializer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.file.Path;

class TeamInitializerTest {
    @Test
    void firstStartHasOnlyAdminAndCatalogAndReopeningPreservesChanges(@TempDir Path dir)
            throws Exception {
        var source =
                new DriverManagerDataSource(
                        "jdbc:h2:file:"
                                + dir.resolve("team")
                                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE",
                        "sa",
                        "");
        var encoder = new BCryptPasswordEncoder();
        var initializer = new TeamInitializer(source, encoder, "InitialTestOnly");
        initializer.run(null);
        var db = JdbcClient.create(source);
        assertThat(db.sql("select username from sys_user").query(String.class).list())
                .containsExactly("admin");
        assertThat(
                        db.sql("select count(*) from department where current_queue_count=0")
                                .query(Integer.class)
                                .single())
                .isEqualTo(8);
        for (String table :
                java.util.List.of(
                        "patient_profile",
                        "patient_vital",
                        "doctor_schedule",
                        "registration",
                        "medical_record",
                        "drug",
                        "billing_record",
                        "prescription",
                        "prescription_item",
                        "exam_order",
                        "exam_schedule_plan")) {
            assertThat(db.sql("select count(*) from " + table).query(Integer.class).single())
                    .as(table)
                    .isZero();
        }
        for (String table : java.util.List.of("exam_item", "exam_dependency", "drug_audit_rule")) {
            assertThat(db.sql("select count(*) from " + table).query(Integer.class).single())
                    .as(table)
                    .isPositive();
        }
        db.sql(
                        "insert into sys_user(username,password_hash,real_name,role) values"
                                + " ('staff','test','测试员工','DOCTOR')")
                .update();
        db.sql("update department set current_queue_count=2 where id=1").update();
        new TeamInitializer(source, encoder, "ChangedTestOnly").run(null);
        assertThat(db.sql("select username from sys_user").query(String.class).list())
                .containsExactlyInAnyOrder("admin", "staff");
        String hash =
                db.sql("select password_hash from sys_user where username='admin'")
                        .query(String.class)
                        .single();
        assertThat(encoder.matches("InitialTestOnly", hash)).isTrue();
        assertThat(encoder.matches("123456", hash)).isFalse();
        assertThat(
                        db.sql("select current_queue_count from department where id=1")
                                .query(Integer.class)
                                .single())
                .isEqualTo(2);
    }
}
