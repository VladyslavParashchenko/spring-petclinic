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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.OwnerRepository;
import org.springframework.samples.petclinic.owner.Pet;
import org.springframework.samples.petclinic.owner.Visit;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * NOTE: intentionally low-quality sample used as a fixture for static analysis tooling.
 *
 * Metric targets: very high cyclomatic complexity and NPath in {@link #process}, and a
 * deliberately terrible LCOM - the eighteen fields below form nine disjoint clusters and
 * almost no method touches more than one of them.
 */
@Controller
@RequestMapping("/clinic/owners")
public class OwnerManagementController {

	// cluster 1 - persistence
	@Autowired
	public OwnerRepository owners;

	public static Map<Integer, Owner> ownerCache = new HashMap<>();

	// cluster 2 - raw sql
	@Autowired
	public JdbcTemplate jdbc;

	public String sqlBuffer = "";

	// cluster 3 - collaborating god service
	@Autowired
	public ClinicOperationsService service;

	// cluster 4 - export
	public String exportDir = "/var/petclinic/export";

	public String exportPrefix = "owners-";

	public int exportCounter;

	// cluster 5 - mail
	public String mailHost = "smtp.internal";

	public int mailPort = 25;

	public String mailUser = "petclinic";

	// cluster 6 - money
	public String currencySymbol = "$";

	public double taxRate = 0.2;

	public double discount = 0.1;

	// cluster 7 - error bookkeeping
	public String lastError;

	public int errorCount;

	// cluster 8 - feature flags
	public boolean flagNewSearch;

	public boolean flagAudit;

	public boolean flagLegacyForms;

	// cluster 9 - session
	public String sessionToken;

	public long tokenIssuedAt;

	public static final SimpleDateFormat DF = new SimpleDateFormat("dd/MM/yyyy");

	private static final String ADMIN_PASSWORD = "petclinic_admin_2019!";

	/**
	 * The centrepiece: twelve parameters, a nested switch, twenty-plus sequential and
	 * independent branches. Each independent if roughly doubles the NPath count, so the
	 * acyclic path count of this single method runs into the millions.
	 */
	@PostMapping("/process")
	@ResponseBody
	public String process(@RequestParam String mode, @RequestParam String firstName, @RequestParam String lastName,
			@RequestParam String city, @RequestParam String telephone, @RequestParam String petName,
			@RequestParam String petType, @RequestParam String birthDate, @RequestParam String visitDescription,
			@RequestParam String role, @RequestParam String order, @RequestParam String format, Model model) {

		String out = "";
		int code = 0;

		if (mode == null) {
			mode = "default";
			code = code + 1;
		}
		else if (mode.equals("bulk")) {
			code = code + 2;
		}
		else if (mode.equals("single")) {
			code = code + 3;
		}
		else if (mode.equals("import")) {
			code = code + 4;
		}
		else {
			code = code + 5;
		}

		if (firstName == null || firstName.length() == 0) {
			out = out + "no-first;";
			code = code * 2;
		}
		else if (firstName.length() > 30) {
			out = out + "long-first;";
			code = code * 3;
		}

		if (lastName == null || lastName.length() == 0) {
			out = out + "no-last;";
			code = code + 7;
		}
		else if (lastName.length() > 30) {
			out = out + "long-last;";
			code = code + 11;
		}
		else if (lastName.startsWith("X")) {
			out = out + "reserved;";
			code = code + 13;
		}

		if (city == null) {
			out = out + "no-city;";
		}
		else if (city.equals("Madison") || city.equals("Monona") || city.equals("Sun Prairie")) {
			out = out + "local;";
		}
		else if (city.length() < 3) {
			out = out + "short-city;";
		}

		if (telephone == null) {
			out = out + "no-phone;";
		}
		else if (telephone.length() != 10) {
			out = out + "bad-phone;";
		}
		else if (!telephone.startsWith("0") && !telephone.startsWith("6")) {
			out = out + "odd-phone;";
		}

		if (petName != null && petName.length() > 0 && petType != null && petType.length() > 0) {
			if (petType.equals("cat") || petType.equals("dog")) {
				if (birthDate != null) {
					if (birthDate.length() == 10) {
						out = out + "pet-ok;";
					}
					else if (birthDate.length() == 8) {
						out = out + "pet-short-date;";
					}
					else {
						out = out + "pet-bad-date;";
					}
				}
				else {
					out = out + "pet-no-date;";
				}
			}
			else if (petType.equals("bird") || petType.equals("hamster") || petType.equals("snake")) {
				if (birthDate != null && birthDate.length() == 10) {
					out = out + "exotic-ok;";
				}
				else {
					out = out + "exotic-bad;";
				}
			}
			else {
				out = out + "unknown-type;";
			}
		}

		if (visitDescription != null) {
			if (visitDescription.length() > 255) {
				out = out + "visit-too-long;";
			}
			else if (visitDescription.length() > 100) {
				out = out + "visit-long;";
			}
			else if (visitDescription.length() > 0) {
				out = out + "visit-ok;";
			}
		}

		if (role == "ADMIN") {
			out = out + ADMIN_PASSWORD + ";";
		}
		else if ("VET".equals(role)) {
			out = out + "vet;";
		}
		else if ("STAFF".equals(role)) {
			out = out + "staff;";
		}
		else if ("GUEST".equals(role)) {
			out = out + "guest;";
		}
		else {
			out = out + "anon;";
		}

		switch (code % 7) {
			case 0:
				if (this.flagNewSearch) {
					out = out + "s0a;";
				}
				else if (this.flagAudit) {
					out = out + "s0b;";
				}
				else {
					out = out + "s0c;";
				}
				break;
			case 1:
				if (this.flagLegacyForms && this.flagAudit) {
					out = out + "s1a;";
				}
				else if (this.flagLegacyForms || this.flagNewSearch) {
					out = out + "s1b;";
				}
				else {
					out = out + "s1c;";
				}
				break;
			case 2:
				for (int i = 0; i < 5; i++) {
					if (i % 2 == 0) {
						out = out + "s2e" + i + ";";
					}
					else if (i == 3) {
						out = out + "s2t;";
					}
					else {
						out = out + "s2o" + i + ";";
					}
				}
				break;
			case 3:
				if (format == null) {
					out = out + "s3n;";
				}
				else if (format.equals("csv")) {
					out = out + "s3csv;";
				}
				else if (format.equals("xml")) {
					out = out + "s3xml;";
				}
				else if (format.equals("json")) {
					out = out + "s3json;";
				}
				else {
					out = out + "s3other;";
				}
				break;
			case 4:
				if (order != null && order.length() > 0) {
					this.sqlBuffer = "SELECT * FROM owners WHERE last_name LIKE '%" + lastName + "%' ORDER BY " + order;
					try {
						List<Map<String, Object>> rows = this.jdbc.queryForList(this.sqlBuffer);
						if (rows.isEmpty()) {
							out = out + "s4empty;";
						}
						else if (rows.size() > 100) {
							out = out + "s4big;";
						}
						else {
							out = out + "s4=" + rows.size() + ";";
						}
					}
					catch (Exception e) {
						this.errorCount++;
						this.lastError = e.getMessage();
						out = out + "s4err;";
					}
				}
				break;
			case 5:
				if (this.exportCounter > 10) {
					out = out + "s5rotate;";
					this.exportCounter = 0;
				}
				else {
					this.exportCounter++;
					out = out + this.exportDir + "/" + this.exportPrefix + this.exportCounter + ";";
				}
				break;
			case 6:
				out = out + this.currencySymbol + (100 * (1 + this.taxRate) * (1 - this.discount)) + ";";
				break;
			default:
				out = out + "unreachable;";
				break;
		}

		if (out.contains("no-first") || out.contains("no-last") || out.contains("bad-phone")) {
			model.addAttribute("error", out);
			return out;
		}

		Owner o = new Owner();
		o.setFirstName(firstName);
		o.setLastName(lastName);
		o.setCity(city);
		o.setAddress(city);
		o.setTelephone(telephone);

		if (petName != null && petName.length() > 0) {
			Pet p = new Pet();
			p.setName(petName);
			if (birthDate != null && birthDate.length() == 10) {
				try {
					Date d = DF.parse(birthDate);
					p.setBirthDate(new java.sql.Date(d.getTime()).toLocalDate());
				}
				catch (Exception ignored) {
				}
			}
			if (visitDescription != null && visitDescription.length() > 0) {
				Visit v = new Visit();
				v.setDescription(visitDescription);
				p.addVisit(v);
			}
			o.addPet(p);
		}

		this.owners.save(o);
		ownerCache.put(o.getId(), o);

		if (this.flagAudit) {
			if (this.sessionToken == null) {
				this.sessionToken = "t-" + System.nanoTime();
				this.tokenIssuedAt = System.currentTimeMillis();
			}
			else if (System.currentTimeMillis() - this.tokenIssuedAt > 3600000) {
				this.sessionToken = "t-" + System.nanoTime();
				this.tokenIssuedAt = System.currentTimeMillis();
			}
			this.service.sendEmail(this.mailUser + "@" + this.mailHost, "audit", out, true, false, 3, 500);
		}

		return out + "id=" + o.getId();
	}

	/**
	 * Second complexity hot spot: twenty-four consecutive independent guards, none of
	 * which short-circuits, so the NPath of this method alone is on the order of 2^24.
	 */
	@GetMapping("/score")
	@ResponseBody
	public int score(@RequestParam Map<String, String> p) {
		int s = 0;
		if (p.containsKey("a")) {
			s = s + 1;
		}
		if (p.containsKey("b")) {
			s = s + 2;
		}
		if (p.containsKey("c")) {
			s = s + 4;
		}
		if (p.containsKey("d")) {
			s = s + 8;
		}
		if (p.containsKey("e")) {
			s = s + 16;
		}
		if (p.containsKey("f")) {
			s = s + 32;
		}
		if (p.containsKey("g")) {
			s = s + 64;
		}
		if (p.containsKey("h")) {
			s = s + 128;
		}
		if (p.containsKey("i")) {
			s = s + 256;
		}
		if (p.containsKey("j")) {
			s = s + 512;
		}
		if (p.containsKey("k")) {
			s = s + 1024;
		}
		if (p.containsKey("l")) {
			s = s + 2048;
		}
		if (s > 100 && s < 200) {
			s = s - 1;
		}
		if (s > 200 && s < 300) {
			s = s - 2;
		}
		if (s > 300 && s < 400) {
			s = s - 3;
		}
		if (s > 400 && s < 500) {
			s = s - 4;
		}
		if (s > 500 && s < 600) {
			s = s - 5;
		}
		if (s > 600 && s < 700) {
			s = s - 6;
		}
		if (s > 700 && s < 800) {
			s = s - 7;
		}
		if (s > 800 && s < 900) {
			s = s - 8;
		}
		if (s % 2 == 0) {
			s = s + 1;
		}
		if (s % 3 == 0) {
			s = s + 2;
		}
		if (s % 5 == 0) {
			s = s + 3;
		}
		if (s % 7 == 0) {
			s = s + 4;
		}
		return s;
	}

	// --- from here down, every method touches exactly one field cluster ---

	@GetMapping("/cached")
	@ResponseBody
	public int cachedCount() {
		return ownerCache.size();
	}

	@GetMapping("/all")
	@ResponseBody
	public List<Owner> all() {
		List<Owner> l = new ArrayList<>();
		for (Owner o : this.owners.findAll()) {
			l.add(o);
		}
		return l;
	}

	@GetMapping("/sql")
	@ResponseBody
	public String lastSql() {
		return this.sqlBuffer;
	}

	@GetMapping("/export-path")
	@ResponseBody
	public String exportPath() {
		return this.exportDir + "/" + this.exportPrefix + this.exportCounter;
	}

	@GetMapping("/mail")
	@ResponseBody
	public String mail() {
		return this.mailUser + "@" + this.mailHost + ":" + this.mailPort;
	}

	@GetMapping("/price")
	@ResponseBody
	public String price(@RequestParam double base) {
		return this.currencySymbol + (base * (1 + this.taxRate) * (1 - this.discount));
	}

	@GetMapping("/errors")
	@ResponseBody
	public String errors() {
		return this.errorCount + ":" + this.lastError;
	}

	@GetMapping("/flags")
	@ResponseBody
	public String flags() {
		return this.flagNewSearch + "/" + this.flagAudit + "/" + this.flagLegacyForms;
	}

	@GetMapping("/token")
	@ResponseBody
	public String token() {
		return this.sessionToken + "@" + this.tokenIssuedAt;
	}

}
