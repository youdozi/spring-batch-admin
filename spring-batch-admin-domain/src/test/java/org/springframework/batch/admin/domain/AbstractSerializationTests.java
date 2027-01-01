/*
 * Copyright 2014-2015 the original author or authors.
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
package org.springframework.batch.admin.domain;

import org.junit.Test;
import tools.jackson.databind.json.JsonMapper;

public abstract class AbstractSerializationTests<T> {

	public abstract void assertJson(String json) throws Exception;

	public abstract void assertObject(T object) throws Exception;

	public abstract T getSerializationValue();

	@Test
	public void testJsonSerialization() throws Exception {
		T value = getSerializationValue();
		assertObject(value);
		assertJson(JsonMapper.builder().build().writeValueAsString(value));
	}

}
