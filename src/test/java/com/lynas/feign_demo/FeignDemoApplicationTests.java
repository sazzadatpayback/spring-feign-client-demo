package com.lynas.feign_demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultHandlers;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;


@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(
        properties = {
                "feign.client.url=http://localhost:9090"
        }
)
@EnableWireMock({
        @ConfigureWireMock(
                name = "my-mock",
                port = 9090)
})
@AutoConfigureMockMvc
class FeignDemoApplicationTests {

    @Autowired
    private FeignSampleClient feignSampleClient;

    //@SpyBean // Deprecated
    @MockitoSpyBean
    private AuthCredentialsService authCredentialsService;

    @Autowired
    private CacheManager cacheManager;

    @Value("${feign.client.url}")
    private String wireMockUrl;

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        cacheManager.getCache(FeignDemoApplication.AUTH_HEADER_CACHE_NAME).clear();
    }

    @Test
    void shouldRetryWithNewAuthHeader_when401IsReceived() throws Exception {
        stubFor(post(urlEqualTo("/products"))
                .willReturn(aResponse().withStatus(401)));
        this.mockMvc.perform(MockMvcRequestBuilders.get("/hello")).andDo(MockMvcResultHandlers.print()).andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.content().string(containsString("hello")));


        verify(authCredentialsService, times(2)).generateAuthHeader();
    }


    @Test
    void contextLoads() {
    }

}
