package com.demo.integrationmap.starter;

import com.demo.integrationmap.starter.feign.FeignCollector;
import com.demo.integrationmap.starter.kafka.KafkaListenerCollector;
import com.demo.integrationmap.starter.kafka.KafkaSendCollector;
import com.demo.integrationmap.starter.mvc.MvcCollector;
import com.demo.integrationmap.starter.scheduling.ScheduledCollector;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Active with {@code integration-map.enabled=true}, or where the active profiles match
 * {@code integration-map.enabled-profiles} (see {@link OnIntegrationMapEnabledCondition}). Each collector
 * switches on with the library it reads (Spring MVC, OpenFeign, Spring Kafka, scheduling), so a service
 * without Kafka still works.
 */
@AutoConfiguration
@Conditional(OnIntegrationMapEnabledCondition.class)
@EnableConfigurationProperties(IntegrationMapProperties.class)
public class IntegrationMapAutoConfiguration {

    @Bean
    DescriptorHolder integrationMapDescriptorHolder() {
        return new DescriptorHolder();
    }

    @Bean
    IntegrationsEndpoint integrationsEndpoint(DescriptorHolder holder) {
        return new IntegrationsEndpoint(holder);
    }

    @Bean
    DescriptorScanner integrationMapDescriptorScanner(ConfigurableApplicationContext applicationContext,
                                                      IntegrationMapProperties properties, DescriptorHolder holder,
                                                      ObjectProvider<OperationCollector> collectors,
                                                      ObjectProvider<ObjectMapper> objectMapper) {
        List<OperationCollector> ordered = collectors.orderedStream().toList();
        DescriptorBuilder builder = new DescriptorBuilder(applicationContext, properties, ordered,
                objectMapper.getIfUnique());
        return new DescriptorScanner(applicationContext, builder, holder);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping")
    static class MvcCollectorConfiguration {
        @Bean
        MvcCollector integrationMapMvcCollector() {
            return new MvcCollector();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {"org.springframework.cloud.openfeign.FeignClient",
            "org.springframework.web.bind.annotation.RequestMapping"})
    static class FeignCollectorConfiguration {
        @Bean
        FeignCollector integrationMapFeignCollector() {
            return new FeignCollector();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.kafka.annotation.KafkaListener")
    static class KafkaCollectorConfiguration {
        @Bean
        KafkaListenerCollector integrationMapKafkaListenerCollector() {
            return new KafkaListenerCollector();
        }

        @Bean
        KafkaSendCollector integrationMapKafkaSendCollector() {
            return new KafkaSendCollector();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.scheduling.annotation.Scheduled")
    static class SchedulingCollectorConfiguration {
        @Bean
        ScheduledCollector integrationMapScheduledCollector() {
            return new ScheduledCollector();
        }
    }
}
