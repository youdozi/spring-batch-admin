/*
 * Copyright 2015 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.batch.admin.configuration;

import javax.sql.DataSource;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.web.HateoasPageableHandlerMethodArgumentResolver;
import org.springframework.data.web.HateoasSortHandlerMethodArgumentResolver;
import org.springframework.data.web.PagedResourcesAssemblerArgumentResolver;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.batch.admin.web.interceptor.ContentTypeInterceptor;
import org.springframework.beans.factory.BeanFactory;

import org.springframework.batch.admin.service.JobService;
import org.springframework.batch.admin.service.SimpleJobService;
import org.springframework.batch.core.configuration.JobRegistry;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportResource;

@Configuration(proxyBeanMethods = false)
@ImportResource({
		"classpath:/META-INF/spring/batch/bootstrap/resources/resources-context.xml",
		"classpath:/META-INF/spring/batch/bootstrap/integration/file-context.xml",
		"classpath:/META-INF/spring/batch/servlet/resources/resources-context.xml",
		"classpath:/META-INF/spring/batch/servlet/manager/controller-context-legacy.xml",
		"classpath:/META-INF/spring/batch/servlet/manager/controller-context.xml",
		"classpath:/META-INF/spring/batch/servlet/manager/manager-context.xml"
})
public class BatchAdminConfiguration {

	@Bean
	JobRegistry batchAdminJobRegistry() {
		return new MapJobRegistry();
	}

	@Bean
	JobService jobService(JobRepository repository, JobOperator operator, @Qualifier("batchAdminJobRegistry") JobRegistry jobs, DataSource dataSource,
			@Value("${spring.batch.jdbc.table-prefix:BATCH_}") String tablePrefix) {
		return new SimpleJobService(repository, operator, jobs, dataSource, tablePrefix);
	}

	@Bean
	WebMvcConfigurer batchAdminWebMvc(
			@Qualifier("pageableResolver") HateoasPageableHandlerMethodArgumentResolver pageable,
			@Qualifier("sortResolver") HateoasSortHandlerMethodArgumentResolver sort,
			@Qualifier("pagedResourcesAssemblerArgumentResolver") PagedResourcesAssemblerArgumentResolver assembler, BeanFactory beanFactory) {
		return new WebMvcConfigurer() {

			@Override
			public void addResourceHandlers(ResourceHandlerRegistry registry) {
				for (String directory : List.of("styles", "images", "js")) {
					registry.addResourceHandler("/resources/" + directory + "/**")
							.addResourceLocations("classpath:/META-INF/" + directory + "/");
				}
			}

			@Override
			public void addInterceptors(InterceptorRegistry registry) {
				var interceptor = new ContentTypeInterceptor();
				interceptor.setExtensions(List.of("rss", "xml", "txt", "json", "properties"));
				interceptor.setBeanFactory(beanFactory);
				registry.addInterceptor(interceptor);
			}

			@Override
			public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
				resolvers.add(sort);
				resolvers.add(pageable);
				resolvers.add(assembler);
			}
		};
	}
}
