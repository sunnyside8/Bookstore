package com.bookstore.migration.changes;

import com.bookstore.migration.config.AdminProperties;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class V002_SeedAdminUserChangeUnitTest {

    @Mock MongoTemplate mongoTemplate;
    PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    V002_SeedAdminUserChangeUnit changeUnit = new V002_SeedAdminUserChangeUnit();

    @Test
    void insertsAdminWithHashedPassword_andNormalisedEmail() {
        when(mongoTemplate.exists(any(Query.class), eq("users"))).thenReturn(false);

        changeUnit.execution(mongoTemplate, encoder, new AdminProperties(" Admin@Shop.com ", "Secret123", "Boss"));

        ArgumentCaptor<Document> doc = ArgumentCaptor.forClass(Document.class);
        verify(mongoTemplate).insert(doc.capture(), eq("users"));
        assertThat(doc.getValue().getString("email")).isEqualTo("admin@shop.com");
        assertThat(doc.getValue().getString("role")).isEqualTo("ADMIN");
        assertThat(doc.getValue().getString("fullName")).isEqualTo("Boss");
        assertThat(encoder.matches("Secret123", doc.getValue().getString("password"))).isTrue();
    }

    @Test
    void leavesExistingUserUntouched() {
        when(mongoTemplate.exists(any(Query.class), eq("users"))).thenReturn(true);

        changeUnit.execution(mongoTemplate, encoder, new AdminProperties("admin@shop.com", "Secret123", null));

        verify(mongoTemplate, never()).insert(any(Document.class), anyString());
    }

    @Test
    void skipsWhenPasswordNotConfigured() {
        changeUnit.execution(mongoTemplate, encoder, new AdminProperties("admin@shop.com", "", null));

        verify(mongoTemplate, never()).exists(any(Query.class), anyString());
        verify(mongoTemplate, never()).insert(any(Document.class), anyString());
    }
}
