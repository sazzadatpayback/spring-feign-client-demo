package com.lynas.feignclientdemo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@EnableFeignClients
@SpringBootApplication
public class FeignClientApplication {

    public static void main(String[] args) {
        SpringApplication.run(FeignClientApplication.class, args);
    }

}

@RestController
@RequestMapping("/client")
class ClientController {

    private final DemoServerFeignClient demoServerFeignClient;

    ClientController(DemoServerFeignClient demoServerFeignClient) {
        this.demoServerFeignClient = demoServerFeignClient;
    }

    @GetMapping("/get")
    public ResponseEntity<String> hello() {
        return ResponseEntity.ok(demoServerFeignClient.hello());
    }
}

@FeignClient(
        name = "DemoServerFeignClient",
        url = "http://localhost:9088/demo",
        configuration = FeignClientConfiguration.class
)
interface DemoServerFeignClient {
    @GetMapping("/get")
    String hello();
}
