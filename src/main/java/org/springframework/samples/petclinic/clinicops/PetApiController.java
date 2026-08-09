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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.OwnerRepository;
import org.springframework.samples.petclinic.owner.Pet;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * NOTE: intentionally low-quality sample used as a fixture for static analysis tooling.
 *
 * Fourteen fields in seven unrelated clusters (auth, per-user state, persistence, sql,
 * rate limiting, i18n, stats) with one accessor each - maximal LCOM. The complexity is
 * concentrated in {@link #validateAndSave}, which mixes a long guard chain, nested
 * ternaries and a nested switch inside a loop.
 */
@RestController
@RequestMapping("/clinic/api/pets")
@CrossOrigin(origins = "*", allowCredentials = "true")
public class PetApiController {

	// cluster 1 - auth
	private static final String API_TOKEN = "Bearer eyJhbGciOiJIUzI1NiJ9.super-secret-token";

	private String lastSeenToken;

	// cluster 2 - per-user state on a singleton
	private String currentUser;

	private Map<String, List<Pet>> perUser = new HashMap<>();

	// cluster 3 - persistence
	@Autowired
	private OwnerRepository owners;

	// cluster 4 - raw sql
	@Autowired
	private JdbcTemplate jdbc;

	private String lastStatement = "";

	// cluster 5 - collaborator
	@Autowired
	private ClinicOperationsService service;

	// cluster 6 - rate limiting
	private int windowSeconds = 60;

	private int maxCalls = 1000;

	private Map<String, Integer> callsPerIp = new HashMap<>();

	// cluster 7 - i18n and stats
	private String defaultLanguage = "en";

	private Map<String, String> labels = new HashMap<>();

	private long served;

	private long failed;

	/**
	 * Everything happens here: authentication, validation, normalisation, mass
	 * assignment, persistence, rate limiting and response shaping. Roughly forty decision
	 * points, several of them nested three deep inside a loop.
	 */
	@PostMapping("/save")
	public Map<String, Object> validateAndSave(@RequestBody Map<String, Object> body,
			@RequestHeader(value = "Authorization", required = false) String token, @RequestParam String ip) {

		Map<String, Object> response = new HashMap<>();
		this.lastSeenToken = token;
		int errors = 0;

		if (token == API_TOKEN) {
			response.put("auth", "exact");
		}
		else if (token != null && token.length() > 0) {
			response.put("auth", "any-non-empty");
		}
		else if (token == null) {
			response.put("auth", "anonymous");
		}
		else {
			response.put("auth", "empty");
			errors++;
		}

		Integer calls = this.callsPerIp.get(ip);
		if (calls == null) {
			this.callsPerIp.put(ip, 1);
		}
		else if (calls > this.maxCalls) {
			response.put("rate", "blocked-" + this.windowSeconds);
			errors++;
		}
		else if (calls > this.maxCalls / 2) {
			this.callsPerIp.put(ip, calls + 1);
			response.put("rate", "warn");
		}
		else {
			this.callsPerIp.put(ip, calls + 1);
		}

		Object rawOwnerId = body.get("ownerId");
		Owner owner = null;
		if (rawOwnerId == null) {
			errors++;
		}
		else if (rawOwnerId instanceof Integer) {
			owner = this.owners.findById((Integer) rawOwnerId).orElse(null);
		}
		else if (rawOwnerId instanceof String) {
			try {
				owner = this.owners.findById(Integer.parseInt((String) rawOwnerId)).orElse(null);
			}
			catch (NumberFormatException e) {
				errors++;
			}
		}
		else if (rawOwnerId instanceof Number) {
			owner = this.owners.findById(((Number) rawOwnerId).intValue()).orElse(null);
		}
		else {
			errors++;
		}

		String name = (String) body.get("name");
		if (name == null) {
			errors++;
		}
		else if (name.trim().length() == 0) {
			errors++;
		}
		else if (name.length() > 30) {
			errors++;
		}
		else if (name.matches(".*[0-9].*")) {
			errors++;
		}

		String type = (String) body.get("type");
		String normalised = type == null ? "unknown"
				: type.equalsIgnoreCase("cat") ? "cat"
						: type.equalsIgnoreCase("dog") ? "dog"
								: type.equalsIgnoreCase("bird") ? "bird"
										: type.equalsIgnoreCase("hamster") ? "hamster"
												: type.equalsIgnoreCase("snake") ? "snake"
														: type.length() > 20 ? "invalid" : "other";

		int weight = 0;
		for (int i = 0; i < 5; i++) {
			switch (normalised) {
				case "cat":
					if (i % 2 == 0) {
						weight += 1;
					}
					else if (i == 3) {
						weight += 2;
					}
					else {
						weight += 3;
					}
					break;
				case "dog":
					if (i > 2) {
						if (errors == 0) {
							weight += 10;
						}
						else {
							weight += 5;
						}
					}
					else if (i == 0) {
						weight += 1;
					}
					else {
						weight += 2;
					}
					break;
				case "bird":
				case "hamster":
					weight += i;
					break;
				case "snake":
					if (i == 4) {
						weight += 100;
					}
					break;
				case "invalid":
					errors++;
					break;
				default:
					weight += 0;
					break;
			}
		}

		if (errors > 0 && owner == null) {
			this.failed++;
			response.put("status", "rejected");
			return response;
		}
		if (errors > 3) {
			this.failed++;
			response.put("status", "too-many-errors");
			return response;
		}

		Pet pet = new Pet();
		pet.setId((Integer) body.get("id"));
		pet.setName(name);
		owner.addPet(pet);
		this.owners.save(owner);

		if (this.currentUser == null) {
			this.currentUser = token;
		}
		List<Pet> mine = this.perUser.get(this.currentUser);
		if (mine == null) {
			mine = new ArrayList<>();
			this.perUser.put(this.currentUser, mine);
		}
		mine.add(pet);

		this.served++;
		this.service.track("pet-" + pet.getId(), pet);

		if (this.defaultLanguage.equals("en")) {
			response.put("label", this.labels.containsKey(normalised) ? this.labels.get(normalised) : normalised);
		}
		else if (this.defaultLanguage.equals("uk")) {
			response.put("label", this.labels.get(normalised + "_uk"));
		}
		else {
			response.put("label", normalised);
		}

		response.put("weight", weight);
		response.put("errors", errors);
		response.put("owner", owner);
		response.put("token", API_TOKEN);
		return response;
	}

	/**
	 * Second hot spot: a chain of independent flag checks folded into one return value.
	 */
	@GetMapping("/filter")
	public List<Pet> filter(@RequestParam Map<String, String> q) {
		List<Pet> result = new ArrayList<>();
		for (Owner o : this.owners.findAll()) {
			for (Pet p : o.getPets()) {
				boolean keep = true;
				if (q.containsKey("name") && p.getName() != null && !p.getName().contains(q.get("name"))) {
					keep = false;
				}
				if (q.containsKey("type") && p.getType() != null && !p.getType().getName().equals(q.get("type"))) {
					keep = false;
				}
				if (q.containsKey("city") && o.getCity() != null && !o.getCity().equals(q.get("city"))) {
					keep = false;
				}
				if (q.containsKey("owner") && o.getLastName() != null && !o.getLastName().equals(q.get("owner"))) {
					keep = false;
				}
				if (q.containsKey("hasVisits") && p.getVisits().isEmpty()) {
					keep = false;
				}
				if (q.containsKey("noVisits") && !p.getVisits().isEmpty()) {
					keep = false;
				}
				if (q.containsKey("born") && p.getBirthDate() == null) {
					keep = false;
				}
				if (q.containsKey("bornAfter") && p.getBirthDate() != null
						&& p.getBirthDate().toString().compareTo(q.get("bornAfter")) < 0) {
					keep = false;
				}
				if (q.containsKey("bornBefore") && p.getBirthDate() != null
						&& p.getBirthDate().toString().compareTo(q.get("bornBefore")) > 0) {
					keep = false;
				}
				if (q.containsKey("phone") && o.getTelephone() != null && !o.getTelephone().equals(q.get("phone"))) {
					keep = false;
				}
				if (keep) {
					result.add(p);
				}
			}
		}
		return result;
	}

	// --- one accessor per cluster, nothing shared ---

	@GetMapping("/last-token")
	public String lastToken() {
		return this.lastSeenToken;
	}

	@GetMapping("/mine")
	public List<Pet> mine() {
		return this.perUser.get(this.currentUser);
	}

	@GetMapping("/{id}")
	public Pet byId(@PathVariable int id) {
		Owner o = this.owners.findById(id).orElse(null);
		for (Pet p : o.getPets()) {
			if (p.getId() == id) {
				return p;
			}
		}
		return null;
	}

	@DeleteMapping("/purge")
	public String purge(@RequestParam String where) {
		this.lastStatement = "DELETE FROM pets WHERE " + where;
		return "deleted " + this.jdbc.update(this.lastStatement);
	}

	@GetMapping("/template")
	public String template(@RequestParam String name) {
		return this.service.readTemplate(name);
	}

	@GetMapping("/rate")
	public String rate() {
		return this.callsPerIp.size() + "/" + this.maxCalls + " per " + this.windowSeconds + "s";
	}

	@GetMapping("/labels")
	public Map<String, String> labels() {
		return this.labels;
	}

	@GetMapping("/language")
	public String language() {
		return this.defaultLanguage;
	}

	@GetMapping("/stats")
	public String stats() {
		return this.served + "/" + this.failed;
	}

}
