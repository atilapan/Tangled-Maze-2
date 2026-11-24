package me.gorgeousone.tangledmaze.generation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/** Counts distinct entrance-to-exit routes without revisiting a junction. */
final class SolutionRoutes<T> {
	private final Map<T, Set<T>> links = new HashMap<>();
	private final T entrance;
	private final T exit;
	private int count;

	SolutionRoutes(T entrance, T exit) {
		this.entrance = entrance;
		this.exit = exit;
	}

	void connect(T a, T b) {
		links.computeIfAbsent(a, key -> new LinkedHashSet<>()).add(b);
		links.computeIfAbsent(b, key -> new LinkedHashSet<>()).add(a);
	}

	void begin(int requested) {
		count = walk(requested + 1, route -> {});
		if (count == 0) {
			throw new InvalidLayoutException("The two openings are disconnected.");
		}
		if (count > requested) {
			throw new InvalidLayoutException("The layout already has more than " + requested
					+ " routes. Try fewer rooms or a different seed.");
		}
	}

	void tryOpening(T a, T b, int requested, BooleanSupplier carve) {
		if (neighbors(a).contains(b)) {
			return;
		}
		connect(a, b);
		int updated = walk(requested + 1, route -> {});
		if (updated > count && updated <= requested && carve.getAsBoolean()) {
			count = updated;
		} else {
			links.get(a).remove(b);
			links.get(b).remove(a);
		}
	}

	/** Rank openings by the shorter independent leg, then by how much of the main route they bypass. */
	<C> void prioritizeSeparation(List<C> openings, Function<C, T> first, Function<C, T> second, int openingLength) {
		if (count != 1) {
			return;
		}
		List<T> main = new ArrayList<>();
		walk(1, main::addAll);
		// With one solution, each connected branch can meet the main route at only one junction.
		Map<T, Branch> branches = new HashMap<>();
		Deque<T> pending = new ArrayDeque<>(main);
		for (int i = 0; i < main.size(); i++) {
			branches.put(main.get(i), new Branch(i, 0));
		}
		while (!pending.isEmpty()) {
			T cell = pending.removeFirst();
			Branch branch = branches.get(cell);
			for (T next : neighbors(cell)) {
				if (!branches.containsKey(next)) {
					branches.put(next, new Branch(branch.mainIndex, branch.distance + 1));
					pending.addLast(next);
				}
			}
		}
		Map<C, Long> scores = new HashMap<>();
		for (C opening : openings) {
			Branch a = branches.get(first.apply(opening));
			Branch b = branches.get(second.apply(opening));
			if (a == null || b == null || a.mainIndex == b.mainIndex) {
				scores.put(opening, 0L);
				continue;
			}
			int mainLeg = Math.abs(a.mainIndex - b.mainIndex);
			int otherLeg = a.distance + b.distance + openingLength;
			int shorterLeg = Math.min(mainLeg, otherLeg);
			scores.put(opening, (long) shorterLeg * (main.size() + 1L) + mainLeg);
		}
		openings.sort(Comparator.<C>comparingLong(scores::get).reversed());
	}

	private static final class Branch {
		final int mainIndex;
		final int distance;

		Branch(int mainIndex, int distance) {
			this.mainIndex = mainIndex;
			this.distance = distance;
		}
	}

	boolean reached(int requested) {
		return count == requested;
	}

	void require(int requested) {
		if (!reached(requested)) {
			throw new InvalidLayoutException("Could only fit " + count + " of " + requested
					+ " routes. Try a larger maze, smaller wall or path widths, or a different seed.");
		}
	}

	int walk(int limit, Consumer<List<T>> useRoute) {
		if (entrance.equals(exit)) {
			useRoute.accept(Collections.singletonList(entrance));
			return 1;
		}
		List<T> route = new ArrayList<>();
		Set<T> visited = new HashSet<>();
		Deque<Iterator<T>> frontier = new ArrayDeque<>();
		route.add(entrance);
		visited.add(entrance);
		frontier.push(neighbors(entrance).iterator());
		int found = 0;
		long stepsRemaining = Math.max(10_000L, 128L * links.size());
		while (!frontier.isEmpty()) {
			Iterator<T> choices = frontier.peek();
			if (!choices.hasNext()) {
				frontier.pop();
				visited.remove(route.remove(route.size() - 1));
				continue;
			}
			if (--stepsRemaining == 0) {
				throw new InvalidLayoutException("Too many overlapping routes to verify the requested solution count.");
			}
			T next = choices.next();
			if (next.equals(exit)) {
				route.add(next);
				useRoute.accept(route);
				route.remove(route.size() - 1);
				if (++found == limit) {
					break;
				}
			} else if (visited.add(next)) {
				route.add(next);
				frontier.push(neighbors(next).iterator());
			}
		}
		return found;
	}

	private Set<T> neighbors(T cell) {
		return links.getOrDefault(cell, Collections.emptySet());
	}
}
