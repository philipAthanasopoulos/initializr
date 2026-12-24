package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import io.spring.initializr.generator.spring.properties.ApplicationProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Lets Hibernate keep records in a cache. It knows what a change touches, also through the
 * associations, which the caching of Spring does not.
 */
class CacheContributor implements ProjectContributor {

    private static final String CAFFEINE = "cache-caffeine";
    private static final String REDIS = "cache-redis";
    private static final String REGION_FACTORY = "CacheRegionFactory";

    private static final String CAFFEINE_REGION_FACTORY = """
            package %s;

            import com.github.benmanes.caffeine.jcache.configuration.CaffeineConfiguration;
            import java.time.Duration;
            import java.util.Map;
            import java.util.OptionalLong;
            import javax.cache.Cache;
            import org.hibernate.boot.spi.SessionFactoryOptions;
            import org.hibernate.cache.jcache.internal.JCacheRegionFactory;
            import org.springframework.boot.convert.DurationStyle;

            /**
             * Creates the caches of Hibernate with the settings in application.properties.
             */
            public class CacheRegionFactory extends JCacheRegionFactory {

                private Duration ttl;

                private long size;

                @Override
                protected void prepareForUse(SessionFactoryOptions options, Map<String, Object> properties) {
                    super.prepareForUse(options, properties);
                    this.ttl = DurationStyle.detectAndParse(String.valueOf(properties.get("cache.ttl")));
                    this.size = Long.parseLong(String.valueOf(properties.get("cache.size")));
                }

                @Override
                protected Cache<Object, Object> createCache(String regionName) {
                    CaffeineConfiguration<Object, Object> configuration = new CaffeineConfiguration<>();
                    configuration.setExpireAfterWrite(OptionalLong.of(this.ttl.toNanos()));
                    // This one has the time of the last change of every table. Without it, old lists would seem new
                    if (!regionName.endsWith(DEFAULT_UPDATE_TIMESTAMPS_REGION_UNQUALIFIED_NAME)) {
                        configuration.setMaximumSize(OptionalLong.of(this.size));
                    }
                    return getCacheManager().createCache(regionName, configuration);
                }

            }
            """;

    private static final String REDIS_REGION_FACTORY = """
            package %s;

            import java.time.Duration;
            import java.util.Map;
            import java.util.concurrent.TimeUnit;
            import javax.cache.Cache;
            import javax.cache.configuration.MutableConfiguration;
            import javax.cache.expiry.CreatedExpiryPolicy;
            import org.hibernate.boot.spi.SessionFactoryOptions;
            import org.hibernate.cache.jcache.internal.JCacheRegionFactory;
            import org.redisson.Redisson;
            import org.redisson.api.RedissonClient;
            import org.redisson.codec.SerializationCodec;
            import org.redisson.config.Config;
            import org.redisson.jcache.configuration.RedissonConfiguration;
            import org.springframework.boot.convert.DurationStyle;

            /**
             * Creates the caches of Hibernate with the settings in application.properties.
             */
            public class CacheRegionFactory extends JCacheRegionFactory {

                private Duration ttl;

                private RedissonClient redisson;

                @Override
                protected void prepareForUse(SessionFactoryOptions options, Map<String, Object> properties) {
                    super.prepareForUse(options, properties);
                    this.ttl = DurationStyle.detectAndParse(String.valueOf(properties.get("cache.ttl")));
                    Config config = new Config();
                    // What Hibernate caches can always be written this way, the default can't write every type
                    config.setCodec(new SerializationCodec());
                    config.useSingleServer().setAddress(String.valueOf(properties.get("cache.url")));
                    this.redisson = Redisson.create(config);
                }

                @Override
                protected Cache<Object, Object> createCache(String regionName) {
                    MutableConfiguration<Object, Object> configuration = new MutableConfiguration<>();
                    configuration.setExpiryPolicyFactory(CreatedExpiryPolicy
                        .factoryOf(new javax.cache.expiry.Duration(TimeUnit.MILLISECONDS, this.ttl.toMillis())));
                    Cache<Object, Object> cache = getCacheManager().createCache(regionName,
                            RedissonConfiguration.fromInstance(this.redisson, configuration));
                    // The fields of an entity can have changed since the last start
                    cache.clear();
                    return cache;
                }

                @Override
                protected void releaseFromUse() {
                    super.releaseFromUse();
                    this.redisson.shutdown();
                }

            }
            """;

    private final ProjectDescription description;

    CacheContributor(ProjectDescription description) {
        this.description = description;
    }

    static boolean isCached(ProjectDescription description) {
        return isRequested(description, CAFFEINE) || isRequested(description, REDIS);
    }

    // The caches are used through JPA
    private static boolean isRequested(ProjectDescription description, String cache) {
        return description.getRequestedDependencies().containsKey(cache)
                && description.getRequestedDependencies().containsKey("data-jpa");
    }

    static void customize(ApplicationProperties properties, ProjectDescription description) {
        if (!isCached(description)) {
            return;
        }
        String jpa = "spring.jpa.properties.";
        String secondLevelCache = jpa + "hibernate.cache.use_second_level_cache";
        // With both, it is the one that is shared
        boolean isRedis = isRequested(description, REDIS);
        properties.add(secondLevelCache, true);
        // One switch for both, lists without their records would be slower than no cache
        properties.add(jpa + "hibernate.cache.use_query_cache", "${" + secondLevelCache + "}");
        properties.add(jpa + "cache.ttl", "10m");
        if (isRedis) {
            properties.add(jpa + "cache.url", "${REDIS_URL:redis://localhost:6379}");
            // Other applications can use the same Redis
            properties.add(jpa + "hibernate.cache.region_prefix", Objects.requireNonNullElse(description.getArtifactId(), "demo"));
        } else {
            properties.add(jpa + "cache.size", 10000);
        }
        properties.add(jpa + "hibernate.cache.region.factory_class", getPackageName(description) + "." + REGION_FACTORY);
        properties.add(jpa + "hibernate.javax.cache.provider", isRedis ? "org.redisson.jcache.JCachingProvider"
                : "com.github.benmanes.caffeine.jcache.spi.CaffeineCachingProvider");
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        if (!isCached(this.description)) {
            return;
        }
        String packageName = getPackageName(this.description);
        Path file = this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage())
                .createSourceFile(packageName, REGION_FACTORY);
        Files.writeString(file, (isRequested(this.description, REDIS) ? REDIS_REGION_FACTORY : CAFFEINE_REGION_FACTORY)
                .formatted(packageName));
    }

    private static String getPackageName(ProjectDescription description) {
        return description.getPackageName() + ".config";
    }

}
