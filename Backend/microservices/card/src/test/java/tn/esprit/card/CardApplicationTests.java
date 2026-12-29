package tn.esprit.card;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"spring.cloud.config.enabled=false", "spring.config.import="})
@org.springframework.test.context.ActiveProfiles("test")
class CardApplicationTests {

    @Test
    void contextLoads() {
    }

}
