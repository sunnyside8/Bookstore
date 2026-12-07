package com.bookstore.migration.changes;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class V003_SeedCategoriesChangeUnitTest {

    @Mock MongoTemplate mongoTemplate;
    V003_SeedCategoriesChangeUnit changeUnit = new V003_SeedCategoriesChangeUnit();

    @Test
    void insertsEveryCategory_withLowerCasedNormalizedName() {
        when(mongoTemplate.exists(any(Query.class), eq("categories"))).thenReturn(false);

        changeUnit.execution(mongoTemplate);

        ArgumentCaptor<Document> docs = ArgumentCaptor.forClass(Document.class);
        verify(mongoTemplate, times(V003_SeedCategoriesChangeUnit.CATEGORIES.size())).insert(docs.capture(), eq("categories"));
        List<Document> inserted = docs.getAllValues();
        assertThat(inserted).extracting(doc -> doc.getString("name")).contains("Fiction", "Science Fiction", "Children's Books");
        Document sciFi = inserted.stream().filter(doc -> doc.getString("name").equals("Science Fiction")).findFirst().orElseThrow();
        assertThat(sciFi.getString("normalizedName")).isEqualTo("science fiction");
        assertThat(sciFi.getString("description")).isNotBlank();
        assertThat(sciFi.getLong("version")).isZero();
    }

    @Test
    void skipsCategoriesThatAlreadyExist() {
        // pretend an admin already created "fantasy"
        when(mongoTemplate.exists(any(Query.class), eq("categories"))).thenAnswer(inv ->
                inv.<Query>getArgument(0).getQueryObject().get("normalizedName").equals("fantasy"));

        changeUnit.execution(mongoTemplate);

        verify(mongoTemplate, times(V003_SeedCategoriesChangeUnit.CATEGORIES.size() - 1)).insert(any(Document.class), eq("categories"));
        verify(mongoTemplate, times(0)).insert(argThat((Document doc) -> "Fantasy".equals(doc.getString("name"))), eq("categories"));
    }
}
