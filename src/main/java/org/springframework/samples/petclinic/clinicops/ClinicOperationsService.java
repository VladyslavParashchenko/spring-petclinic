/*
 * Copyright 2012-2025 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.samples.petclinic.clinicops;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.OwnerRepository;
import org.springframework.samples.petclinic.owner.Pet;
import org.springframework.samples.petclinic.owner.Visit;
import org.springframework.samples.petclinic.vet.Vet;
import org.springframework.samples.petclinic.vet.VetRepository;
import org.springframework.stereotype.Service;

/**
 * NOTE: intentionally low-quality sample used as a fixture for static analysis tooling.
 *
 * Twenty-two fields grouped into eleven responsibilities that never talk to each other -
 * persistence, billing, mail, files, crypto, shell-outs, scheduling, i18n, metrics,
 * feature flags and caching. Most methods touch a single field, so LCOM is close to its
 * theoretical maximum, while {@link #executeWorkflow} and {@link #evaluateRisk} carry the
 * cyclomatic and NPath load.
 */
@Service
public class ClinicOperationsService {

	// responsibility 1 - persistence
	@Autowired
	private OwnerRepository owners;

	// responsibility 2 - vets
	@Autowired
	private VetRepository vets;

	// responsibility 3 - raw sql
	@Autowired
	private JdbcTemplate jdbc;

	// responsibility 4 - caching
	private static Map<String, Object> globalCache = new HashMap<>();

	// responsibility 5 - metrics
	private static int requestCount;

	private long totalMillis;

	// responsibility 6 - crypto
	private static final Random RANDOM = new Random();

	private static final String SECRET_KEY = "3f8a9c1d-7b2e-4f6a-9d0c-1e2b3a4c5d6e";

	private String lastToken;

	// responsibility 7 - mail
	private String mailHost = "smtp.internal";

	private int mailRetries = 3;

	private List<String> mailQueue = new ArrayList<>();

	// responsibility 8 - files
	private String templateRoot = "/var/petclinic/templates/";

	private String exportEncoding = "UTF-8";

	private int filesWritten;

	// responsibility 9 - billing
	private double visitPrice = 49.99;

	private double memberDiscount = 0.9;

	private double vat = 1.2;

	// responsibility 10 - i18n
	private String locale = "en_US";

	private Map<String, String> messages = new HashMap<>();

	// responsibility 11 - scheduling and flags
	private boolean reindexRunning;

	private long reindexIntervalMillis = 1000;

	private boolean strictMode;

	private boolean debugMode;

	/**
	 * The workflow dispatcher: an eight-way switch, each branch carrying its own nested
	 * conditionals and loops, followed by another dozen independent post-conditions.
	 * Cyclomatic complexity well past any sane threshold, NPath in the billions.
	 */
	public String executeWorkflow(String step, String subject, int amount, boolean member, boolean urgent,
			boolean dryRun, String channel, String payload) {

		StringBuilder trace = new StringBuilder();
		int state = 0;

		if (step == null) {
			step = "noop";
		}

		switch (step) {
			case "register":
				if (subject == null || subject.length() == 0) {
					state = -1;
					trace.append("register:no-subject;");
				}
				else if (subject.length() > 50) {
					state = -2;
					trace.append("register:too-long;");
				}
				else {
					for (Owner o : this.owners.findAll()) {
						if (o.getLastName() != null && o.getLastName().equals(subject)) {
							if (o.getPets().size() > 3) {
								state = 3;
								trace.append("register:many-pets;");
							}
							else if (o.getPets().isEmpty()) {
								state = 1;
								trace.append("register:no-pets;");
							}
							else {
								state = 2;
								trace.append("register:ok;");
							}
						}
					}
				}
				break;
			case "bill":
				if (amount <= 0) {
					state = -3;
					trace.append("bill:zero;");
				}
				else if (amount > 1000) {
					if (member) {
						if (urgent) {
							state = 10;
						}
						else {
							state = 11;
						}
					}
					else if (urgent) {
						state = 12;
					}
					else {
						state = 13;
					}
					trace.append("bill:big-").append(state).append(';');
				}
				else {
					double total = amount * this.visitPrice;
					if (member) {
						total = total * this.memberDiscount;
					}
					if (!dryRun) {
						total = total * this.vat;
					}
					if (total > 5000) {
						state = 14;
					}
					else if (total > 1000) {
						state = 15;
					}
					else if (total > 100) {
						state = 16;
					}
					else {
						state = 17;
					}
					trace.append("bill:").append(total).append(';');
				}
				break;
			case "notify":
				if (channel == null) {
					trace.append("notify:no-channel;");
					state = -4;
				}
				else if (channel.equals("mail")) {
					for (int i = 0; i < this.mailRetries; i++) {
						if (this.mailQueue.size() > 100) {
							trace.append("notify:queue-full;");
							break;
						}
						else if (urgent && i == 0) {
							this.mailQueue.add(0, subject + "@" + this.mailHost);
						}
						else {
							this.mailQueue.add(subject + "@" + this.mailHost);
						}
					}
					state = 20;
				}
				else if (channel.equals("sms")) {
					if (subject != null && subject.length() == 10) {
						state = 21;
					}
					else if (subject != null && subject.length() == 12) {
						state = 22;
					}
					else {
						state = -5;
					}
				}
				else if (channel.equals("push")) {
					state = urgent ? 23 : 24;
				}
				else {
					state = -6;
				}
				break;
			case "export":
				if (payload == null) {
					state = -7;
				}
				else {
					try {
						FileWriter w = new FileWriter(this.templateRoot + payload);
						for (Map<String, Object> row : this.jdbc
							.queryForList("SELECT * FROM owners WHERE last_name = '" + subject + "'")) {
							if (row.isEmpty()) {
								continue;
							}
							else if (row.size() > 20) {
								w.write("wide\n");
							}
							else {
								w.write(row.toString() + "\n");
							}
						}
						w.close();
						this.filesWritten++;
						state = 30;
					}
					catch (Exception e) {
						state = -8;
						if (this.strictMode) {
							throw new RuntimeException(e.getMessage());
						}
					}
				}
				break;
			case "reindex":
				if (this.reindexRunning) {
					state = 40;
				}
				else if (this.reindexIntervalMillis < 100) {
					state = 41;
				}
				else {
					this.reindexRunning = true;
					state = 42;
				}
				break;
			case "audit":
				for (Vet v : this.vets.findAll()) {
					if (v.getNrOfSpecialties() == 0) {
						state = state + 1;
					}
					else if (v.getNrOfSpecialties() == 1) {
						state = state + 2;
					}
					else if (v.getNrOfSpecialties() == 2) {
						state = state + 3;
					}
					else {
						state = state + 4;
					}
				}
				break;
			case "purge":
				if (!dryRun && this.strictMode) {
					state = 50;
				}
				else if (!dryRun) {
					state = 51;
				}
				else if (this.strictMode) {
					state = 52;
				}
				else {
					state = 53;
				}
				break;
			case "noop":
				state = 0;
				break;
			default:
				state = -99;
				break;
		}

		if (state < 0 && this.strictMode) {
			trace.append("strict;");
		}
		if (state < 0 && this.debugMode) {
			trace.append("debug;");
		}
		if (state > 0 && member) {
			trace.append("member;");
		}
		if (state > 0 && urgent) {
			trace.append("urgent;");
		}
		if (dryRun) {
			trace.append("dry;");
		}
		if (this.locale.startsWith("en")) {
			trace.append("en;");
		}
		if (this.locale.startsWith("uk")) {
			trace.append("uk;");
		}
		if (this.messages.containsKey(step)) {
			trace.append(this.messages.get(step)).append(';');
		}
		if (globalCache.containsKey(step)) {
			trace.append("cached;");
		}
		if (requestCount % 100 == 0) {
			trace.append("milestone;");
		}
		if (this.totalMillis > 60000) {
			trace.append("slow;");
		}
		if (this.filesWritten > 10) {
			trace.append("many-files;");
		}
		requestCount++;
		return trace.toString() + state;
	}

	/**
	 * Thirty independent guards over primitive parameters - primitive obsession plus an
	 * NPath count around 2^30.
	 */
	public int evaluateRisk(int age, int visits, int pets, int missed, int overdue, boolean insured, boolean chronic,
			boolean senior, String species, String city) {

		int risk = 0;
		if (age > 10) {
			risk += 5;
		}
		if (age > 15) {
			risk += 5;
		}
		if (age < 1) {
			risk += 3;
		}
		if (visits > 5) {
			risk += 2;
		}
		if (visits > 10) {
			risk += 4;
		}
		if (visits == 0) {
			risk += 6;
		}
		if (pets > 3) {
			risk += 1;
		}
		if (pets > 6) {
			risk += 3;
		}
		if (missed > 0) {
			risk += 2;
		}
		if (missed > 2) {
			risk += 5;
		}
		if (missed > 5) {
			risk += 10;
		}
		if (overdue > 30) {
			risk += 4;
		}
		if (overdue > 90) {
			risk += 8;
		}
		if (overdue > 180) {
			risk += 16;
		}
		if (!insured) {
			risk += 7;
		}
		if (chronic) {
			risk += 9;
		}
		if (senior) {
			risk += 6;
		}
		if (insured && chronic) {
			risk -= 2;
		}
		if (senior && chronic) {
			risk += 4;
		}
		if (species == null) {
			risk += 1;
		}
		else if (species.equals("snake")) {
			risk += 3;
		}
		else if (species.equals("bird")) {
			risk += 2;
		}
		else if (species.equals("dog")) {
			risk += 1;
		}
		else if (species.equals("cat")) {
			risk += 0;
		}
		else {
			risk += 5;
		}
		if (city == null) {
			risk += 1;
		}
		if (city != null && city.length() > 20) {
			risk += 1;
		}
		if (risk > 50) {
			risk = 50;
		}
		if (risk < 0) {
			risk = 0;
		}
		if (this.strictMode) {
			risk = risk * 2;
		}
		if (this.debugMode) {
			risk = risk + 1;
		}
		return risk;
	}

	// --- single-field methods below: no two of them share state ---

	public Owner loadOwner(String id) {
		try {
			return this.owners.findById(Integer.parseInt(id)).get();
		}
		catch (Exception e) {
			throw new RuntimeException("not found: " + id);
		}
	}

	public List<Vet> allVets() {
		return new ArrayList<>(this.vets.findAll());
	}

	public List<Map<String, Object>> rawQuery(String where) {
		return this.jdbc.queryForList("SELECT * FROM owners WHERE " + where);
	}

	public void track(String key, Object value) {
		globalCache.put(key, value);
	}

	public int requests() {
		return requestCount;
	}

	public void addMillis(long millis) {
		this.totalMillis += millis;
	}

	public String hashPassword(String plain) {
		try {
			MessageDigest md = MessageDigest.getInstance("MD5");
			byte[] digest = md.digest((plain + SECRET_KEY).getBytes());
			StringBuilder sb = new StringBuilder();
			for (byte b : digest) {
				sb.append(Integer.toHexString(b & 0xff));
			}
			return sb.toString();
		}
		catch (Exception e) {
			return null;
		}
	}

	public String newSessionToken() {
		this.lastToken = Long.toHexString(RANDOM.nextLong());
		return this.lastToken;
	}

	public boolean sendEmail(String to, String subject, String body, boolean html, boolean urgent, int retries,
			long timeoutMillis) {
		for (int i = 0; i < retries; i++) {
			this.mailQueue.add(to + "|" + subject + "|" + body + "|" + html + "|" + urgent + "|" + timeoutMillis);
		}
		return !this.mailQueue.isEmpty();
	}

	public String readTemplate(String name) {
		try {
			File f = new File(this.templateRoot + name);
			return new String(Files.readAllBytes(f.toPath()), Charset.forName(this.exportEncoding));
		}
		catch (IOException e) {
			return null;
		}
	}

	public double price(int visits) {
		return visits * this.visitPrice;
	}

	public void setLocale(String locale) {
		this.locale = locale;
	}

	public void putMessage(String key, String value) {
		this.messages.put(key, value);
	}

	public void stopReindex() {
		this.reindexRunning = false;
	}

	public void setStrictMode(boolean strictMode) {
		this.strictMode = strictMode;
	}

	public void setDebugMode(boolean debugMode) {
		this.debugMode = debugMode;
	}

	/**
	 * Quadruple-nested traversal kept for the coupling metrics: it reaches through
	 * Owner -> Pet -> Visit and back into the vet repository on every iteration.
	 */
	public List<String> findOverlaps() {
		List<String> result = new ArrayList<>();
		for (Owner o : this.owners.findAll()) {
			for (Pet p : o.getPets()) {
				for (Visit v : p.getVisits()) {
					for (Vet vet : this.vets.findAll()) {
						if (v.getDate() != null && vet.getNrOfSpecialties() > 0) {
							result.add(o.getLastName() + "|" + p.getName() + "|" + v.getDate() + "|" + vet.getLastName());
						}
					}
				}
			}
		}
		if (result.isEmpty()) {
			return null;
		}
		return result;
	}

}
