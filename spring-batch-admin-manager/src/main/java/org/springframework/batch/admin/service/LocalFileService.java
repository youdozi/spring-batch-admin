/*
 * Copyright 2009-2010 the original author or authors.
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
package org.springframework.batch.admin.service;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;


import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ContextResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.Assert;

/**
 * An implementation of {@link FileService} that deals with files only in the
 * local file system. Files and triggers are created in subdirectories of the
 * Java temporary directory.
 * 
 * @author Dave Syer
 * 
 */
public class LocalFileService implements FileService, InitializingBean {

	private File outputDir = new File(System.getProperty("java.io.tmpdir", "/tmp"), "batch/files");

	private FileSender fileSender;

	public void setFileSender(FileSender fileSender) {
		this.fileSender = fileSender;
	}

	/**
	 * The output directory to store new files. Defaults to
	 * <code>${java.io.tmpdir}/batch/files</code>.
	 * @param outputDir the output directory to set
	 */
	public void setOutputDir(File outputDir) {
		this.outputDir = outputDir;
	}

	public void afterPropertiesSet() throws IOException {
		Assert.state(fileSender != null, "A FileSender must be provided");
		var path = outputDir.toPath().toAbsolutePath().normalize();
		Files.createDirectories(path);
		if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
			throw new IllegalStateException("Upload directory must be a real directory without symbolic links");
		}
		outputDir = path.toRealPath().toFile();
	}

	public FileInfo createFile(String path) throws IOException {
		path = sanitize(path);
		var result = new FileInfo(path);
		var dest = resolve(result.getFileName());
		Files.createDirectories(dest.getParent());
		Files.createFile(dest);
		return result;
	}

	public boolean publish(FileInfo dest) throws IOException {
		fileSender.send(getResource(dest.getPath()).getFile());
		return true;
	}

	public int countFiles() {
		try {
			return files("**").size();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot list files", ex);
		}
	}

	public List<FileInfo> getFiles(int startFile, int pageSize) throws IOException {
		var groups = new java.util.HashSet<String>();
		return files("**").stream().map(file -> {
			var shortFile = file.shortPath();
			return groups.add(shortFile.getPath()) ? shortFile : file;
		}).skip(startFile).limit(pageSize).toList();
	}

	private List<FileInfo> files(String pattern) throws IOException {
		var root = outputDir.toPath();
		var matcher = new AntPathMatcher();
		try (var files = Files.walk(root)) {
			return files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
					.map(path -> root.relativize(path).toString().replace(File.separatorChar, '/'))
					.filter(path -> matcher.match(pattern, path))
					.map(FileInfo::new).sorted().toList();
		}
	}

	public int delete(String pattern) throws IOException {
		int deleted = 0;
		for (FileInfo file : files(sanitize(pattern))) {
			if (Files.deleteIfExists(resolve(file.getPath()))) {
				deleted++;
			}
		}
		return deleted;
	}

	public Resource getResource(String path) {
		String name = sanitize(path);
		var info = new FileInfo(name);
		try {
			var direct = resolve(name);
			if (Files.isRegularFile(direct, LinkOption.NOFOLLOW_LINKS)) {
				return new FileServiceResource(direct.toFile(), name);
			}
			var matches = files(info.getPattern());
			var file = resolve(matches.isEmpty() ? info.getFileName() : matches.get(0).getPath());
			return new FileServiceResource(file.toFile(), name);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Cannot resolve file", ex);
		}
	}

	private Path resolve(String name) {
		var root = outputDir.toPath();
		var resolved = root;
		for (Path segment : Path.of(sanitize(name))) {
			resolved = resolved.resolve(segment);
			if (Files.isSymbolicLink(resolved)) {
				throw new IllegalArgumentException("Symbolic links are not allowed");
			}
		}
		return resolved;
	}

	public File getUploadDirectory() {
		return outputDir;
	}

	/**
	 * Normalize file separators to "/" and strip leading prefix and separators
	 * to create a simple relative path.
	 * 
	 * @param path the raw path
	 * @return a sanitized version
	 */
	private String sanitize(String path) {
		var normalized = path.replace('\\', '/');
		if (normalized.startsWith("files:")) {
			normalized = normalized.substring("files:".length()).replaceFirst("^/+", "");
		}
		if (normalized.isBlank() || normalized.startsWith("/") || normalized.contains(":")
				|| Arrays.stream(normalized.split("/", -1)).anyMatch(
						segment -> segment.isEmpty() || segment.equals(".") || segment.equals(".."))) {
			throw new IllegalArgumentException("A file path must be relative to the upload directory");
		}
		return normalized;
	}

	private static class FileServiceResource extends FileSystemResource implements ContextResource {

		private final String path;

		public FileServiceResource(File file, String path) {
			super(file);
			this.path = path;
		}

		public String getPathWithinContext() {
			return path;
		}

	}

}
