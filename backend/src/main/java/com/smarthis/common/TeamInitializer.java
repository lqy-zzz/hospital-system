package com.smarthis.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

import javax.sql.DataSource;

/** 团队实训。只初始化全新的 H2 库，不覆盖团队注册的数据。 */
@Component
@Profile("team")
public class TeamInitializer implements ApplicationRunner {
    private final DataSource dataSource;
    private final BCryptPasswordEncoder passwords;
    private final String initialPassword;

    public TeamInitializer(
            DataSource dataSource,
            BCryptPasswordEncoder passwords,
            @Value("${smarthis.initial-admin-password}") String initialPassword) {
        this.dataSource = dataSource;
        this.passwords = passwords;
        this.initialPassword = initialPassword;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (var connection = dataSource.getConnection()) {
            var metadata = connection.getMetaData();
            if (!"H2".equals(metadata.getDatabaseProductName())) {
                throw new IllegalStateException("team 仅用于本机 H2 实训库");
            }
            try (var tables =
                    metadata.getTables(null, connection.getSchema(), "%", new String[] {"TABLE"})) {
                if (tables.next()) return;
            }
            // 只取权威结构中的建表语句，绝不在团队库执行重建脚本中的 DROP。
            String ddl =
                    new ClassPathResource("demo/schema.sql")
                            .getContentAsString(StandardCharsets.UTF_8);
            var schema = new ResourceDatabasePopulator();
            schema.setSqlScriptEncoding("UTF-8");
            schema.addScript(
                    new ByteArrayResource(
                            ddl.replaceAll("(?im)^DROP TABLE IF EXISTS .*", "")
                                    .getBytes(StandardCharsets.UTF_8)));
            schema.populate(connection);
            connection.setAutoCommit(false);
            try (var insert =
                    connection.prepareStatement(
                            "insert into sys_user (username, password_hash, real_name, role,"
                                + " on_duty_status) values ('admin', ?, '系统管理员', 'ADMIN',"
                                + " 'ON_DUTY')")) {
                var catalog =
                        new ResourceDatabasePopulator(new ClassPathResource("team-catalog.sql"));
                catalog.setSqlScriptEncoding("UTF-8");
                catalog.populate(connection);
                insert.setString(1, passwords.encode(initialPassword));
                insert.executeUpdate();
                connection.commit();
            } catch (Exception error) {
                connection.rollback();
                throw error;
            }
        }
    }
}
