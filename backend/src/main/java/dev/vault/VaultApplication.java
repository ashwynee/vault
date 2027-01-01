package dev.vault;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import com.fasterxml.jackson.core.StreamReadConstraints;
@SpringBootApplication
@EnableScheduling
public class VaultApplication {
    public static void main(String[] args) {
        if(Boolean.getBoolean("vault.desktop"))VaultDesktop.launch(args);
        else SpringApplication.run(VaultApplication.class,args);
    }
    @Bean Jackson2ObjectMapperBuilderCustomizer limits(){
        return builder->builder.postConfigurer(mapper->mapper.getFactory().setStreamReadConstraints(StreamReadConstraints.builder().maxStringLength(73_000_000).maxNestingDepth(32).build()));
    }
}
