package com.chat.im.chatgroup;

import java.sql.DatabaseMetaData;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class GroupChatSummarySchemaUpdater implements ApplicationRunner {

    private static final Set<String> COMPATIBLE_TEXT_TYPES = Set.of("text", "mediumtext", "longtext");

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        if (!isMySqlFamily()) {
            return;
        }

        String currentType = jdbcTemplate.query(
            """
                SELECT DATA_TYPE
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'group_chat_summary'
                  AND COLUMN_NAME = 'content'
                """,
            rs -> rs.next() ? rs.getString("DATA_TYPE") : null
        );

        if (currentType == null) {
            return;
        }

        String normalizedType = currentType.toLowerCase(Locale.ROOT);
        if (COMPATIBLE_TEXT_TYPES.contains(normalizedType)) {
            return;
        }

        log.info("Upgrading group_chat_summary.content column from {} to LONGTEXT", normalizedType);
        jdbcTemplate.execute("ALTER TABLE group_chat_summary MODIFY COLUMN content LONGTEXT NOT NULL");
    }

    private boolean isMySqlFamily() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String databaseProductName = metaData.getDatabaseProductName();
            if (databaseProductName == null) {
                return false;
            }
            String normalized = databaseProductName.toLowerCase(Locale.ROOT);
            return normalized.contains("mysql") || normalized.contains("mariadb");
        } catch (SQLException exception) {
            log.warn("Skipping group chat summary schema check because database metadata could not be read", exception);
            return false;
        }
    }
}
