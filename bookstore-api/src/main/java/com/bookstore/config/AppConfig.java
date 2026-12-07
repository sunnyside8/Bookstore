package com.bookstore.config;

import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.FromStringDeserializer;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.bson.types.ObjectId;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;

import java.time.Clock;

@Configuration
@EnableMongoAuditing
public class AppConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Uses the MongoDB driver's own java.time codecs, which store a {@code LocalDate} as midnight UTC whatever
     * the server's timezone. A release date is therefore always stored as the same instant, which the
     * duplicate-edition check relies on.
     */
    @Bean
    MongoCustomConversions mongoCustomConversions() {
        return MongoCustomConversions.create(MongoCustomConversions.MongoConverterConfigurationAdapter::useNativeDriverJavaTimeCodecs);
    }

    /**
     * ObjectIds travel over the API as their 24-character hex string. A malformed id in a request body
     * fails deserialization, which becomes a 400. Path and query parameters are converted by Spring MVC
     * through {@code new ObjectId(String)}, so a malformed one is a 400 too.
     */
    @Bean
    Jackson2ObjectMapperBuilderCustomizer objectIdAsHexString() {
        return builder -> builder
                .serializerByType(ObjectId.class, ToStringSerializer.instance)
                .deserializerByType(ObjectId.class, new ObjectIdDeserializer());
    }

    static class ObjectIdDeserializer extends FromStringDeserializer<ObjectId> {

        ObjectIdDeserializer() {
            super(ObjectId.class);
        }

        @Override
        protected ObjectId _deserialize(String value, DeserializationContext ctxt) {
            return new ObjectId(value);
        }
    }
}
