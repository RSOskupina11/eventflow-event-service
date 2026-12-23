package com.eventflow.event.config;

import com.eventflow.etcd.config.ConfigurationProvider;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

public final class TestSettings {
  private TestSettings() {
  }

  public static ConfigurationProvider provider() {
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application.yaml"));
    var environment = new MockEnvironment();
    environment.getPropertySources().addLast(new PropertiesPropertySource("defaults", yaml.getObject()));
    return new ConfigurationProvider(environment, EventSettings.dynamicSchema());
  }
}
