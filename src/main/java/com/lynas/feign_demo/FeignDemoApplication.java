package com.lynas.feign_demo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategy;
import com.fasterxml.jackson.databind.util.StdDateFormat;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.github.benmanes.caffeine.cache.Caffeine;
import feign.*;
import feign.codec.ErrorDecoder;
import feign.jackson.JacksonDecoder;
import feign.jackson.JacksonEncoder;
import feign.slf4j.Slf4jLogger;
import okhttp3.OkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES;
import static com.lynas.feign_demo.FeignDemoApplication.AUTH_HEADER_CACHE_NAME;

@EnableCaching
@SpringBootApplication
public class FeignDemoApplication {

    public static final String AUTH_HEADER_CACHE_NAME = "AUTH_HEADER_CACHE";

    public static void main(String[] args) {
        SpringApplication.run(FeignDemoApplication.class, args);
    }

    @Bean
    FeignSampleClient feignSampleClient(FeignService feignService) {
        return feignService.buildFeignClientWithGcpUserCredentials(FeignSampleClient.class);
    }

    @Bean
    public CacheManager cacheManager() {
        var cacheManager = new CaffeineCacheManager();
        cacheManager.registerCustomCache(AUTH_HEADER_CACHE_NAME, Caffeine.newBuilder()
                .expireAfterAccess(10, TimeUnit.MINUTES)
                .build());
        return cacheManager;
    }

}

@Service
class FeignService {
    @Value("${feign.client.url}")
    private String url;

    private final SampleInterceptor interceptor;
    private final CacheManager cacheManager;

    FeignService(SampleInterceptor interceptor, CacheManager cacheManager) {
        this.interceptor = interceptor;
        this.cacheManager = cacheManager;
    }

    public <T> T buildFeignClientWithGcpUserCredentials(final Class<T> clazz) {
        AuthErrorRetryer authErrorRetryer = new AuthErrorRetryer(cacheManager, 2, AUTH_HEADER_CACHE_NAME);

        final OkHttpClient okHttpClient = getOkHttpClient();
        final ObjectMapper objectMapper = getFeignObjectMapper();
        final Feign.Builder builder = Feign.builder() //
                .client(new feign.okhttp.OkHttpClient(okHttpClient)) //
                .retryer(authErrorRetryer)
                .encoder(new JacksonEncoder(objectMapper)) //
                .decoder(new JacksonDecoder(objectMapper))//
                .errorDecoder(new StaleAuthErrorDecoder())
                .logger(new Slf4jLogger(clazz)) //
                .logLevel(Logger.Level.FULL);
        builder.requestInterceptor(interceptor);
        return builder.target(clazz, url);
    }

    public OkHttpClient getOkHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(10)) // Connection timeout
                .readTimeout(Duration.ofSeconds(30))    // Read timeout
                .writeTimeout(Duration.ofSeconds(30))   // Write timeout
                .build();
    }

    public static ObjectMapper getFeignObjectMapper() {
        final ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.configure(FAIL_ON_UNKNOWN_PROPERTIES, false); // If GCP sends us unexpected fields not defined in our Swagger API (e.g., 'timestamp'), we shouldn't fail.
        objectMapper.setPropertyNamingStrategy(PropertyNamingStrategy.SNAKE_CASE);
        objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        objectMapper.setDateFormat(new StdDateFormat());
        objectMapper.registerModule(new ParameterNamesModule());
        objectMapper.registerModule(new Jdk8Module());
        objectMapper.registerModule(new JavaTimeModule());

        return objectMapper;
    }
}

@RestController
class TestController {
    private final FeignSampleClient client;

    TestController(FeignSampleClient client) {
        this.client = client;
    }

    @GetMapping("/hello")
    public String hello() throws JsonProcessingException {
        Product product = new Product("x", 5.5);
        try {
            var response = client.samplePostCall(product);
            System.out.println(new ObjectMapper().writeValueAsString(response));
        } catch (Exception e) {
            System.out.println("Something went wrong");
            System.out.println(e.getMessage());
        }

        return "hello";
    }
}

record Product(
        String name,
        Double price
) {
}

interface FeignSampleClient {

    @RequestLine("POST /products")
    @Headers({"Content-Type: application/json"})
    SampleResponse samplePostCall(Product product);
}

record SampleResponse(
        boolean repeatable
){}


@Component
class SampleInterceptor implements RequestInterceptor {

    private final AuthCredentialsService authCredentialsService;

    SampleInterceptor(AuthCredentialsService authCredentialsService) {
        this.authCredentialsService = authCredentialsService;
    }

    public void apply(RequestTemplate template) {
        template.header("X-Serverless-Authorization", authCredentialsService.generateAuthHeader());
    }

}

class AuthErrorRetryer implements Retryer {

    private final CacheManager cacheManager;
    private final int maxAttempts;
    private final String cacheToClear;
    private int attempt;

    AuthErrorRetryer(CacheManager cacheManager, int maxAttempts, String cacheToClear) {
        this.cacheManager = cacheManager;
        this.maxAttempts = maxAttempts;
        this.cacheToClear = cacheToClear;
        this.attempt = 1;
    }

    @Override
    public void continueOrPropagate(RetryableException e) {
        this.attempt++;
        if (attempt > maxAttempts) {
            throw e;
        }
        cacheManager.getCache(cacheToClear).clear();
        System.out.println("Continue Retry cache clear");
    }

    @Override
    public Retryer clone() {
        return new AuthErrorRetryer(cacheManager, maxAttempts, cacheToClear);
    }
}

@Service
@CacheConfig(cacheNames = AUTH_HEADER_CACHE_NAME)
class AuthCredentialsService {
    @Cacheable
    public String generateAuthHeader() {
        var authHeader = UUID.randomUUID().toString();
        System.out.println("AuthHeader: " + authHeader);
        return authHeader;
    }
}

class StaleAuthErrorDecoder implements ErrorDecoder {

    private final ErrorDecoder defaultDecoder = new Default();

    @Override
    public Exception decode(String methodKey, Response response) {
        // We want to retry only for 401 and 403 status codes
        if (response.status() == 401 || response.status() == 403) {
            return new RetryableException(
                    response.status(), "", response.request().httpMethod(), 1L, response.request()
            );

        }
        // For all other errors, delegate to the default decoder
        return defaultDecoder.decode(methodKey, response);
    }
}