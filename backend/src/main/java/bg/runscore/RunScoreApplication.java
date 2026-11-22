package bg.runscore;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RunScoreApplication {

    public static void main(String[] args) {
        SpringApplication.run(RunScoreApplication.class, args);
    }
}
