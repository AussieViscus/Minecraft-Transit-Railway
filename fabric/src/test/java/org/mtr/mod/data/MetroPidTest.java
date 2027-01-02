package org.mtr.mod.data;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.*;
import org.mtr.core.operation.ArrivalResponse;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mod.client.MetroPidTexture;
import org.mtr.mod.data.MetroPid.Service;
import org.mtr.mod.data.MetroPid.Stop;
import org.mtr.mod.data.MetroPid.Style;
import org.mtr.mod.packet.PacketMetroDepartures;
import org.mtr.mod.packet.PacketUpdateMetroPid;

import java.awt.Font;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.core.data.TransportMode.TRAIN;

class MetroPidTest {
	private static final Stop HERE = new Stop("Footscray", false);
	private static final Stop CALL = new Stop("North Melbourne", false);
	private static final Stop PASS = new Stop("South Kensington", true);
	private static final long NOW = 1800000000000L;

	private Service service(int color, Stop... stops) {
		final List<Stop> pattern = new ArrayList<>();
		pattern.add(HERE);
		Collections.addAll(pattern, stops);
		return new Service("2", color, "City Loop", false, NOW, NOW + 60000, NOW + 1200, pattern);
	}

	@Test
	void patternsMinuteCountdownAndDuplicatePlatformRows() {
		final Service local = service(0xF0BA19, CALL, CALL);
		final Service limited = service(0x812EA9, PASS, CALL, CALL);
		final Service express = service(0x008156, PASS, PASS, CALL);
		assertEquals("Stopping All Stations", local.description);
		assertEquals("Limited Express", limited.description);
		assertEquals("Express", express.description);
		assertEquals("2 min", local.countdown(NOW - 1));
		assertEquals("1 min", local.countdown(NOW + 39999));
		assertEquals("NOW", local.countdown(NOW + 40000));
		assertEquals("NOW", local.countdown(NOW + 70000));
		final List<Service> selected = MetroPid.rows(new long[]{5, 7, 5, 5}, Map.of(5L, List.of(local, limited), 7L, List.of(express)));
		assertEquals(Arrays.asList(local, express, limited, null), selected);
		final List<Stop> many = new ArrayList<>(Collections.nCopies(50, PASS));
		many.add(CALL);
		final Service longExpress = service(0x008156, many.toArray(new Stop[0]));
		assertEquals("Express", longExpress.description);
		assertEquals(MetroPid.MAX_STOPS, longExpress.stops.size());
		assertSame(HERE, longExpress.stops.get(0));
		assertTrue(longExpress.stops.stream().skip(1).allMatch(stop -> stop.express));
	}

	@Test
	void platformRequestsRepliesAndOrderedBrushRowsRoundTrip(@TempDir Path save) {
		final SimClock sim = new SimClock(save);
		final Platform[] p = generateJourney(sim, false);
		final long[] ids = {p[0].getId(), p[1].getId(), p[2].getId(), 73};
		final PacketMetroDepartures request = new PacketMetroDepartures(17, ids);
		roundTrip(request, PacketMetroDepartures::new);
		roundTrip(new PacketMetroDepartures(request, new MetroPid.Timetable(sim)), PacketMetroDepartures::new);
		final org.mtr.mapping.holder.BlockPos pos = new org.mtr.mapping.holder.BlockPos(1, 12, 20);
		roundTrip(new PacketUpdateMetroPid(pos, new long[]{ids[1], ids[1], 0, ids[0]}), PacketUpdateMetroPid::new);
		roundTrip(new PacketUpdateMetroPid(pos, new long[]{ids[2]}), PacketUpdateMetroPid::new);
		sim.stop();
	}

	private static ByteBuf encode(PacketHandler packet) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		packet.write(sender);
		sender.send(frame -> frame.setLong(0, 0), Runnable::run);
		return bytes;
	}

	private static void roundTrip(PacketHandler packet, Function<PacketBufferReceiver, PacketHandler> decode) {
		final ByteBuf bytes = encode(packet);
		try {
			PacketBufferReceiver.receive(bytes, reader -> {
				final ByteBuf restored = encode(decode.apply(reader));
				try {
					assertEquals(bytes, restored);
				} finally {
					restored.release();
				}
			}, Runnable::run);
		} finally {
			bytes.release();
		}
	}

	@Test
	void shorterCasesKeepTheirTopEdgeAndTheirExistingWidth() {
		assertEquals(44, MetroPid.SCREEN_WIDTH);
		for (Style style : Style.values()) {
			final float top = style.compact ? 15.5F : 31.5F;
			final float border = style.compact ? 1.25F : 2F;
			assertEquals(style.compact ? 15F : 26F, top - style.caseBottom);
			assertEquals(top - border, style.screenCentre + style.screenHeight / 2);
			assertEquals(style.caseBottom + border, style.screenCentre - style.screenHeight / 2);
			final float clearance = 4 - (style.compact ? 1 : 2) + style.caseBottom / 16;
			assertTrue(clearance > 2);
		}
	}

	@Test
	void textureDetailFollowsViewingDistanceWithoutChangingLayout() {
		final Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		final List<Service> rows = Collections.singletonList(service(0x812EA9, PASS, CALL, CALL));
		for (Style style : Style.values()) {
			final Set<String> keys = new HashSet<>();
			final MetroPidTexture.Page full = new MetroPidTexture.Page(style, rows, NOW);
			for (int width : new int[]{200, 600, 1200}) {
				final MetroPidTexture.Page page = new MetroPidTexture.Page(style, rows, NOW, width);
				assertTrue(keys.add(page.key));
				assertEquals(full.barHeight, page.barHeight);
				assertEquals(full.mainWidth, page.mainWidth);
				assertEquals(full.mainHeight, page.mainHeight);
				final BufferedImage display = MetroPidTexture.paint(page, font, font);
				assertEquals(display.getWidth(), page.textureWidth);
				assertEquals(display.getHeight(), page.textureHeight);
				assertEquals(display.getWidth() * style.screenHeight, display.getHeight() * MetroPid.SCREEN_WIDTH);
				assertEquals(full.key, new MetroPidTexture.Page(style, rows, NOW, 1600).key);
			}
		}
	}

	@Test
	void everyScreenPaintsAndOnlyPlatformBoardsChangeForDoorClosure() {
		final Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		final Service service = service(0x812EA9, PASS, CALL, CALL);
		final Service before = new Service(service.platform, service.color, service.destination, false, service.scheduled, service.expected, 0, service.stops);
		final Service terminal = new Service("1", 0x15A399, "Werribee", true, NOW, NOW, 0, List.of());
		for (Style style : Style.values()) {
			final boolean station = style == Style.STATION;
			final List<Service> rows = List.of(service, terminal, service, terminal);
			final MetroPidTexture.Page closing = new MetroPidTexture.Page(style, rows, NOW);
			final MetroPidTexture.Page normal = new MetroPidTexture.Page(style, List.of(before, terminal, service, terminal), NOW);
			assertEquals(station, closing.barHeight == 0);
			assertEquals(station, closing.key.equals(normal.key));
			// A delayed refresh cannot bring the route back once the strip has finished.
			final MetroPidTexture.Page interlock = new MetroPidTexture.Page(style, rows, service.closingUntil + 500);
			assertEquals(closing.barHeight, interlock.barHeight);
			assertEquals(closing.key, interlock.key);
			final BufferedImage board = MetroPidTexture.paint(normal, font, font);
			assertEquals(service.color, board.getRGB(22, station ? 30 : 3) & 0xFFFFFF);
			if (station) assertEquals(terminal.color, board.getRGB(22, 225) & 0xFFFFFF);
			for (List<Service> content : List.of(rows, Collections.singletonList(terminal), Collections.<Service>emptyList())) {
				final BufferedImage painted = MetroPidTexture.paint(new MetroPidTexture.Page(style, content, NOW), font, font);
				assertEquals(MetroPidTexture.WIDTH, painted.getWidth());
				assertEquals(style.compact ? 350 : 616, painted.getHeight());
				assertEquals(painted.getWidth() * style.screenHeight, painted.getHeight() * MetroPid.SCREEN_WIDTH);
			}
		}
	}

	@Test
	void liveClockShowsSecondsOnEveryDesignWhileDepartureTimesStayInMinutes() {
		final long at = ZonedDateTime.of(2027, 1, 2, 11, 59, 59, 0, ZoneId.systemDefault()).toInstant().toEpochMilli();
		assertEquals("11:59:59 am", MetroPid.clock(at, false));
		assertEquals("12:00:00 pm", MetroPid.clock(at + 1000, false));
		assertEquals("11:59:59", MetroPid.clock(at, true));
		assertEquals("12:00:00", MetroPid.clock(at + 1000, true));
		assertEquals("11:59am", MetroPid.time(at, false));
		assertEquals("11:59", MetroPid.time(at, true));
		final Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		final Service next = new Service("2", 0x773D97, "Depot", false, at, at + 20000, 0, List.of(HERE, CALL));
		final List<Service> rows = List.of(next, next, next, Service.dropOffOnly("1", 0x771199));
		for (Style style : Style.values()) {
			final MetroPidTexture.Page first = new MetroPidTexture.Page(style, rows, at);
			final MetroPidTexture.Page second = new MetroPidTexture.Page(style, rows, at + 1000);
			assertEquals(first.key, second.key, "The clock should not invalidate the timetable");
			assertNotEquals(first.clockKey, second.clockKey);
			assertEquals(first.clockKey, new MetroPidTexture.Page(style, List.of(), at + 999, 200).clockKey);
			assertTrue(first.key.contains("|" + MetroPid.time(at, style.legacy) + "|NOW"));
			final BufferedImage a = MetroPidTexture.paint(first, font, font);
			final BufferedImage b = MetroPidTexture.paint(second, font, font);
			int changed = 0;
			for (int y = 0; y < a.getHeight(); y++) {
				for (int x = 0; x < a.getWidth(); x++) {
					if (a.getRGB(x, y) != b.getRGB(x, y)) {
						assertTrue(x >= first.clockX && y >= first.clockY, style.name());
						changed++;
					}
				}
			}
			assertTrue(changed > 100, style.name());
		}
	}

	@Test
	void onlyTheCurrentStationGetsTheRouteColourOnEveryPlatformBoard() {
		final Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		for (final Style style : Style.values()) {
			if (style == Style.STATION) continue;
			for (final int colour : new int[]{0x773D97, 0xE3A5E1}) {
				final Service service = new Service("1", colour, "Depot", false, NOW, NOW, 0, List.of(HERE, new Stop("Depot", false)));
				final MetroPidTexture.Page page = new MetroPidTexture.Page(style, List.of(service), NOW);
				final BufferedImage display = MetroPidTexture.paint(page, font, font);
				final int top = style.compact ? 125 : 149;
				final int line = style.compact ? (page.mainHeight - 9 - top) / (style.legacy ? 6 : 4) : 44;
				// Count the highlight away from the route line and station ticks.
				for (int row = 0; row < 2; row++) {
					int pixels = 0;
					for (int y = top + row * line; y < top + (row + 1) * line; y++) {
						for (int x = 40; x < 105; x++) if ((display.getRGB(x, y) & 0xFFFFFF) == colour) pixels++;
					}
					if (row == 0) assertTrue(pixels > 500, style.name());
					else assertEquals(0, pixels, style.name());
				}
			}
		}
	}

	@Test
	void generatedJourneyFindsPassThroughAndUsesTheNewTripAtTheSharedPlatform(@TempDir Path save) {
		final SimClock sim = new SimClock(save);
		final Platform[] platforms = generateJourney(sim, false);
		final Platform a = platforms[0], b = platforms[1], c = platforms[2];
		final MetroPid.Timetable table = new MetroPid.Timetable(sim);
		final Map<Long, List<Service>> departures = table.sample(new long[]{a.getId(), b.getId(), c.getId()});
		final List<Service> first = departures.get(a.getId());
		assertEquals(2, first.size());
		assertEquals("Flagstaff", first.get(0).destination);
		assertEquals("Limited Express", first.get(0).description);
		assertEquals("Footscray", first.get(0).stops.get(0).name);
		assertEquals("South Kensington", first.get(0).stops.get(1).name);
		assertEquals(4, first.get(0).stops.size());
		assertTrue(first.get(1).terminating);
		assertEquals("Stopping All Stations", departures.get(b.getId()).get(0).description);
		assertEquals("North Melbourne", departures.get(b.getId()).get(0).stops.get(0).name);
		assertEquals("Flagstaff", departures.get(b.getId()).get(0).stops.get(1).name);
		final Service onward = departures.get(c.getId()).get(0);
		assertFalse(onward.terminating);
		assertEquals("Footscray", onward.destination);
		assertEquals(0x824299, onward.color);
		assertEquals("Express", onward.description);
		assertEquals("Flagstaff", onward.stops.get(0).name);
		assertEquals(4, onward.stops.size());
		sim.stop();
	}

	@Test
	void changingOnlyTheCurveReplansFutureDeparturesWithoutReplacingActiveTrains(@TempDir Path save) throws Exception {
		final SimClock sim = new SimClock(save);
		final long platform = generateJourney(sim, false)[1].getId();
		final Siding siding = sim.sidings.iterator().next();
		final long original = departureTime(sim, platform);
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		siding.simulateTrain(50, frames);
		final java.lang.reflect.Field field = Siding.class.getDeclaredField("vehicles");
		field.setAccessible(true);
		final Set<?> vehicles = (Set<?>) field.get(siding);
		final Vehicle running = (Vehicle) vehicles.iterator().next();
		running.simulate(50, frames, null);
		running.startUp(0, sim.getCurrentMillis() + 60000);
		assertTrue(running.getIsOnRoute());
		final Siding draft = new Siding(new JsonReader(Utilities.getJsonObjectFromData(siding)), sim);
		draft.setSpeedCurve(5, 0.75, 0.8, 25, 0.7, 0.7, 90, 0.5, 0.6);
		new UpdateDataRequest(sim).addSiding(draft).update();
		final long first = departureTime(sim, platform);
		assertTrue(first > original, "Changing the curve should update the arrival estimate");
		draft.setSpeedCurve(5, 0.75, 0.8, 25, 0.25, 0.4, 90, 0.5, 0.6);
		new UpdateDataRequest(sim).addSiding(draft).update();
		assertTrue(departureTime(sim, platform) > first, "Changing a single row should replan the trip");
		assertTrue(vehicles.contains(running));
		assertFalse(running.vehicleExtraData.getPerformance().scaled());
		draft.setSpeedCurve();
		new UpdateDataRequest(sim).addSiding(draft).update();
		assertEquals(original, departureTime(sim, platform));
		assertTrue(vehicles.contains(running));
		sim.stop();
	}

	private static long departureTime(SimClock sim, long platform) {
		return new MetroPid.Timetable(sim).sample(new long[]{platform}).get(platform).get(0).scheduled;
	}

	@Test
	void passengerRulesFollowTheJourneyAndOnlyMaskTheAffectedDeparture(@TempDir Path save) {
		final SimClock sim = new SimClock(save);
		final Platform[] p = generateJourney(sim, false);
		final long[] ids = {p[0].getId(), p[1].getId(), p[2].getId()};
		final Route out = sim.routes.stream().filter(route -> route.getColor() == 0x0072AB).findFirst().orElseThrow();
		final Route back = sim.routes.stream().filter(route -> route.getColor() == 0x824299).findFirst().orElseThrow();
		final MetroPid.Timetable timetable = new MetroPid.Timetable(sim);
		final Service unrestricted = timetable.sample(ids).get(ids[0]).get(0);

		// Send an actual dashboard update against an already generated timetable.
		final Route updated = new Route(new JsonReader(Utilities.getJsonObjectFromData(out)), sim);
		updated.getRoutePlatforms().get(1).setStopType(RoutePlatformData.StopType.PICK_UP_ONLY);
		updated.getRoutePlatforms().get(2).setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
		final UpdateDataRequest edit = new UpdateDataRequest(sim).addRoute(updated);
		new UpdateDataRequest(new JsonReader(Utilities.getJsonObjectFromData(edit)), sim).update();
		back.getRoutePlatforms().get(1).setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
		sim.advance(101);
		final Map<Long, List<Service>> departures = timetable.sample(ids);
		final Service atOrigin = departures.get(ids[0]).get(0);
		assertEquals(unrestricted.expected, atOrigin.expected);
		assertEquals("Flagstaff", atOrigin.destination);
		assertEquals("Express", atOrigin.description);
		assertEquals(4, atOrigin.stops.size());
		assertEquals("Footscray", atOrigin.stops.get(0).name);
		assertEquals("North Melbourne", atOrigin.stops.get(2).name);
		assertFalse(atOrigin.stops.get(0).express);
		assertTrue(atOrigin.stops.get(1).express);
		assertTrue(atOrigin.stops.get(2).express);
		assertFalse(atOrigin.stops.get(3).express);
		final Service boarding = departures.get(ids[1]).get(0);
		assertFalse(boarding.dropOffOnly);
		assertEquals("North Melbourne", boarding.stops.get(0).name);
		assertFalse(boarding.stops.get(0).express);
		assertEquals("Stopping All Stations", boarding.description);
		assertEquals("Flagstaff", boarding.destination);
		assertFalse(departures.get(ids[2]).get(0).dropOffOnly, "Shared end/start adopts the onward trip");
		assertEquals("Footscray", departures.get(ids[2]).get(0).destination);
		assertDropOffOnly(departures.get(ids[0]).get(1));
		assertEquals(0x824299, departures.get(ids[0]).get(1).color);
		final PacketMetroDepartures request = new PacketMetroDepartures(17, ids);
		roundTrip(new PacketMetroDepartures(request, timetable), PacketMetroDepartures::new);

		final ObjectArrayList<ArrivalResponse> arrivals = new ObjectArrayList<>();
		sim.sidings.iterator().next().getArrivals(sim.getCurrentMillis(), p[0], 4, arrivals);
		final ArrivalResponse origin = new ArrivalResponse(new JsonReader(Utilities.getJsonObjectFromData(arrivals.get(0))));
		assertEquals(0, origin.getPidStopIndex());
		assertTrue(origin.isPidPickUpOnly(1));
		assertFalse(origin.isPidPickUpOnly(2));
		assertFalse(origin.isPidDropOffOnly());
		assertTrue(new ArrivalResponse(new JsonReader(Utilities.getJsonObjectFromData(arrivals.get(1)))).isPidDropOffOnly());

		out.getRoutePlatforms().get(1).setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
		sim.advance(101);
		assertDropOffOnly(timetable.sample(ids).get(ids[1]).get(0));
		assertFalse(timetable.sample(ids).get(ids[0]).get(0).stops.get(2).express);
		roundTrip(new PacketMetroDepartures(request, timetable), PacketMetroDepartures::new);
		out.getRoutePlatforms().get(1).setStopType(RoutePlatformData.StopType.NORMAL);
		sim.advance(101);
		assertFalse(timetable.sample(ids).get(ids[1]).get(0).dropOffOnly);
		sim.stop();
	}

	private static void assertDropOffOnly(Service restricted) {
		assertTrue(restricted.dropOffOnly);
		assertEquals("Not Taking Suburban Passengers", restricted.description);
		assertEquals("", restricted.destination);
		assertEquals("", restricted.countdown(NOW));
		assertEquals(0, restricted.scheduled);
		assertEquals(0, restricted.expected);
		assertEquals(0, restricted.closingUntil);
		assertTrue(restricted.stops.isEmpty());
	}

	@Test
	void dropOffMessageNeverAdvertisesTimesOrDoorWarningsInAnyLayout() {
		final Service restricted = Service.dropOffOnly("3", 0x753F98);
		final Service normal = service(0x0072AB, PASS, CALL);
		final Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
		for (Style style : Style.values()) {
			final MetroPidTexture.Page page = new MetroPidTexture.Page(style, Arrays.asList(restricted, restricted, restricted, restricted), NOW);
			assertEquals(0, page.barHeight);
			assertFalse(page.key.contains("NOW"));
			assertFalse(page.key.contains(" min"));
			assertFalse(page.key.contains("|" + MetroPid.time(0, style.legacy)));
			assertNotEquals(page.key, new MetroPidTexture.Page(style, List.of(normal, restricted), NOW).key);
			final BufferedImage display = MetroPidTexture.paint(page, font, font);
			assertEquals(restricted.color, display.getRGB(22, style == Style.STATION ? 30 : 3) & 0xFFFFFF);
		}
	}

	@Test
	void throughWarningStartsAtThirtySecondsAndKeepsTheRealDepartureQueue() {
		final Service next = new Service("2", 0x773C99, "Depot", false, NOW + 180000, NOW + 180000, 0, List.of(HERE, CALL));
		final Service restricted = Service.dropOffOnly("3", 0x773C99);
		final List<Service> departures = List.of(next);
		assertSame(departures, MetroPid.displayRows("2", departures, NOW + 30001, NOW));
		final List<Service> warning = MetroPid.displayRows("2", departures, NOW + 30000, NOW);
		final Service message = warning.get(0);
		assertTrue(message.passing);
		assertFalse(message.terminating || message.dropOffOnly);
		assertEquals("STAND CLEAR", message.destination);
		assertEquals("The next train does not stop. Please stand behind the yellow line.", message.description);
		assertEquals("", message.countdown(NOW));
		assertTrue(MetroPid.displayRows("2", List.of(), NOW, NOW + 120000).get(0).passing);
		assertSame(next, warning.get(1));
		assertSame(departures, MetroPid.displayRows("2", departures, 0, NOW));
		final List<Service> station = MetroPid.rows(new long[]{3, 2, 2, 1}, Map.of(2L, warning, 3L, List.of(restricted)));
		assertEquals(Arrays.asList(restricted, message, next, null), station);
		final Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		for (final Style style : Style.values()) {
			final boolean multi = style == Style.STATION;
			final List<Service> rows = multi ? station : warning;
			final MetroPidTexture.Page page = new MetroPidTexture.Page(style, rows, NOW);
			assertEquals(0, page.barHeight);
			assertNotEquals(page.key, new MetroPidTexture.Page(style, departures, NOW).key);
			assertNotEquals(page.key, new MetroPidTexture.Page(style, List.of(restricted), NOW).key);
			final BufferedImage image = MetroPidTexture.paint(page, font, font);
			assertEquals(MetroPid.WARNING_YELLOW, image.getRGB(20, multi ? page.height / 4 + 50 : 5) & 0xFFFFFF);
			assertTrue(page.key.contains("Depot"));
		}
	}

	@Test
	void delayedTrainRetainsTheOriginalScheduledTime(@TempDir Path save) throws Exception {
		final SimClock sim = new SimClock(save);
		final Platform[] stops = generateJourney(sim, false, 800);
		final Siding siding = sim.sidings.iterator().next();
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		siding.simulateTrain(50, frames);
		final Vehicle train = firstVehicle(siding);
		train.simulate(50, frames, null);
		final MetroPid.Timetable board = new MetroPid.Timetable(sim);
		final long[] ids = {stops[1].getId()};
		final Service advertised = board.sample(ids).get(ids[0]).get(0);
		sim.advance(60000);
		train.startUp(0, sim.getCurrentMillis());
		for (int tick = 0; tick < 60; tick++) advanceTrain(sim, siding, frames);
		final Service onTime = board.sample(ids).get(ids[0]).get(0);
		// Hold the active train at the same position for five minutes.
		sim.advance(300000);
		final Service late = board.sample(ids).get(ids[0]).get(0);
		assertEquals(advertised.scheduled, onTime.scheduled);
		assertEquals(advertised.scheduled, late.scheduled);
		assertEquals(onTime.expected + 300000, late.expected);
		for (Style style : Style.values()) {
			final MetroPidTexture.Page page = new MetroPidTexture.Page(style, List.of(late), board.now());
			assertTrue(page.key.contains("|" + MetroPid.time(advertised.scheduled, style.legacy) + "|" + late.countdown(board.now())));
		}
		sim.stop();
	}

	@Test
	void expressWarningTracksTheFrontAndRearOfAnActualTrain(@TempDir Path save) throws Exception {
		checkExpressWarning(save, 800);
	}

	@Test
	void shortApproachUsesTheUpcomingDispatchToGiveThirtySecondsNotice(@TempDir Path save) throws Exception {
		checkExpressWarning(save, 50);
	}

	@Test
	void preDispatchWarningCrossesMidnightAndCancelsWhenTheSidingGoesManual(@TempDir Path save) throws Exception {
		final SimClock sim = new SimClock(save);
		sim.advance(Math.floorMod(-NOW, 86400000L) - 59000);
		generateJourney(sim, false);
		final Siding siding = sim.sidings.iterator().next();
		final long id = sim.platforms.stream().filter(p -> p.area.getName().equals("South Kensington")).findFirst().orElseThrow().getId();
		final MetroPid.Timetable timetable = new MetroPid.Timetable(sim);
		final long[] ids = {id};
		sim.advance(56000);
		timetable.sample(ids);
		assertEquals(0, timetable.passEntryTime(id), "No train available to dispatch");
		siding.simulateTrain(50, null);
		final Vehicle train = firstVehicle(siding);
		train.simulate(50, null, null);
		sim.advance(100);
		timetable.sample(ids);
		assertTrue(MetroPid.warnForPass(timetable.passEntryTime(id), timetable.now()));
		assertFalse(train.getIsOnRoute());
		siding.setIsManual(true);
		sim.advance(100);
		timetable.sample(ids);
		assertEquals(0, timetable.passEntryTime(id), "Parked manual train");
		train.startUp(-1, sim.getCurrentMillis());
		sim.advance(100);
		timetable.sample(ids);
		assertTrue(MetroPid.warnForPass(timetable.passEntryTime(id), timetable.now()), "Actual departure");
		sim.stop();
	}

	@Test
	void aReversingTrainWarnsForTheReturnPassButNeverForItsStops(@TempDir Path save) throws Exception {
		final SimClock sim = new SimClock(save);
		final Platform[] calls = generateJourney(sim, true, 360);
		final Siding siding = sim.sidings.iterator().next();
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		siding.simulateTrain(50, frames);
		final Vehicle train = firstVehicle(siding);
		train.simulate(50, frames, null);
		sim.advance(60000);
		train.startUp(0, sim.getCurrentMillis());

		// A and C are reversals. At B the train calls outbound and passes inbound.
		final MetroPid.Timetable timetable = new MetroPid.Timetable(sim);
		final long[] ids = Arrays.stream(calls).mapToLong(Platform::getId).toArray();
		int passes = 0, callsAtB = 0;
		boolean warning = false, open = false;
		for (int tick = 0; tick < 7000 && passes < 2; tick++) {
			advanceTrain(sim, siding, frames);
			timetable.sample(ids);
			assertEquals(0, timetable.passEntryTime(ids[0]), "Warning at the lap boundary");
			assertEquals(0, timetable.passEntryTime(ids[2]), "Warning at the turnback");
			final boolean active = MetroPid.warnForPass(timetable.passEntryTime(ids[1]), timetable.now());
			final boolean boarding = train.vehicleExtraData.getDoorMultiplier() > 0 && !train.isMoving() &&
					train.vehicleExtraData.getThisPlatformId() == ids[1];
			if (boarding && !open) callsAtB++;
			if (boarding) assertFalse(active);
			if (warning && !active) {
				passes++;
				assertEquals(passes, callsAtB);
			}
			warning = active;
			open = boarding;
		}
		assertEquals(2, passes);
		sim.stop();
	}

	private void checkExpressWarning(Path save, int distance) throws Exception {
		final SimClock sim = new SimClock(save);
		final Platform[] stops = generateJourney(sim, false, distance);
		final Platform through = sim.platforms.stream().filter(p -> p.area.getName().equals("South Kensington")).findFirst().orElseThrow();
		final Platform adjacent = platform(sim, distance + 500, "Other");
		sim.sync();
		for (Route route : sim.routes) {
			if (route.getRoutePlatforms().size() == 3) {
				route.getRoutePlatforms().get(0).setStopType(RoutePlatformData.StopType.PICK_UP_ONLY);
				route.getRoutePlatforms().get(1).setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
			}
		}
		final Siding siding = sim.sidings.iterator().next();
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		siding.simulateTrain(50, frames);
		final Vehicle train = firstVehicle(siding);
		train.simulate(50, frames, null);
		final java.lang.reflect.Field progress = org.mtr.core.generated.data.VehicleSchema.class.getDeclaredField("railProgress");
		progress.setAccessible(true);
		final PathData target = train.vehicleExtraData.immutablePath.stream().filter(p -> p.getRail().isPlatform() && p.getSavedRailBaseId() == 0).findFirst().orElseThrow();
		final long[] ids = {through.getId(), stops[0].getId(), stops[1].getId(), adjacent.getId()};
		final MetroPid.Timetable board = new MetroPid.Timetable(sim);
		long warning = 0, entered = 0, cleared = 0;
		boolean tailOnly = false;
		sim.advance(20000);
		for (int tick = 0; tick < 3200; tick++) {
			if (sim.getCurrentMillis() == NOW + 60000) train.startUp(0, sim.getCurrentMillis());
			advanceTrain(sim, siding, frames);
			final long now = board.now();
			final Map<Long, List<Service>> departures = board.sample(ids);
			final long entry = board.passEntryTime(ids[0]);
			final boolean active = MetroPid.warnForPass(entry, now);
			final double nose = progress.getDouble(train);
			assertTrue(departures.get(ids[0]).isEmpty(), "Passing train became a departure");
			for (int i = 1; i < ids.length; i++) assertFalse(MetroPid.warnForPass(board.passEntryTime(ids[i]), now), "Wrong platform " + i);
			if (active && warning == 0) {
				warning = now;
				roundTrip(new PacketMetroDepartures(new PacketMetroDepartures(5, ids), board), PacketMetroDepartures::new);
			}
			if (nose >= target.getStartDistance() && entered == 0) entered = now;
			if (nose - train.vehicleExtraData.getTotalVehicleLength() < target.getEndDistance()) {
				if (warning != 0) assertTrue(active, "Warning disappeared before the rear cleared");
				if (nose > target.getEndDistance() && !tailOnly) {
					tailOnly = true;
					// Even a long hold with just the rear on the rail must not expire the warning.
					sim.advance(120000);
					board.sample(ids);
					assertTrue(MetroPid.warnForPass(board.passEntryTime(ids[0]), board.now()));
				}
			} else {
				if (cleared == 0) cleared = now;
				if (now >= cleared + 100) {
					assertFalse(active, "Warning survived rear clearance");
					break;
				}
			}
		}
		assertTrue(warning != 0 && entered > warning && tailOnly && cleared > entered);
		assertEquals(30000, entered - warning, 600, "Lead time to the start of the rail");
		sim.stop();
	}

	private static Vehicle firstVehicle(Siding siding) throws Exception {
		final java.lang.reflect.Field vehicles = Siding.class.getDeclaredField("vehicles");
		vehicles.setAccessible(true);
		return (Vehicle) ((Set<?>) vehicles.get(siding)).iterator().next();
	}

	private static void advanceTrain(SimClock sim, Siding siding, ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames) {
		sim.advance(50);
		sim.rails.forEach(rail -> rail.tick1(sim));
		Collections.swap(frames, 0, 1);
		frames.get(1).clear();
		siding.simulateTrain(50, frames);
	}

	@Test
	void closingWarningFollowsActualDoorsAtEachCallAndTheReturnToDepot(@TempDir Path save) throws Exception {
		checkClosingWarnings(save, Journey.SCHEDULED);
	}

	@Test
	void closingAtTheEndOfALapUsesTheFirstDepartureOfTheNextLap(@TempDir Path save) throws Exception {
		checkClosingWarnings(save, Journey.REPEATING);
	}

	@Test
	void pickUpAndDropOffCallsStillStopAndCycleTheDoors(@TempDir Path save) throws Exception {
		checkClosingWarnings(save, Journey.RESTRICTED);
	}

	@Test
	void warningEndsAtAnEmptyBoardAfterAOneOffDispatch(@TempDir Path save) throws Exception {
		checkClosingWarnings(save, Journey.ONE_OFF);
	}

	@Test
	void warningDoesNotHideTheNextServiceToTheSameDestination(@TempDir Path save) throws Exception {
		checkClosingWarnings(save, Journey.FOLLOWING);
	}

	private enum Journey { SCHEDULED, REPEATING, RESTRICTED, ONE_OFF, FOLLOWING }

	private void checkClosingWarnings(Path save, Journey journey) throws Exception {
		final SimClock sim = new SimClock(save);
		final boolean repeat = journey == Journey.REPEATING;
		final Platform[] platforms = generateJourney(sim, repeat);
		if (journey == Journey.RESTRICTED) {
			for (Route route : sim.routes) {
				route.getRoutePlatforms().get(0).setStopType(RoutePlatformData.StopType.PICK_UP_ONLY);
				route.getRoutePlatforms().get(1).setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
			}
		}
		final Siding siding = sim.sidings.iterator().next();
		if (journey == Journey.ONE_OFF) {
			siding.setIsManual(true);
			siding.startGeneratingDepartures();
		} else if (journey == Journey.FOLLOWING) {
			assertTrue(siding.addDeparture((sim.getCurrentMillis() + 240000) % 86400000));
		}
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		siding.simulateTrain(50, frames);
		final Vehicle train = firstVehicle(siding);
		train.simulate(50, frames, null);
		sim.advance(60000);
		train.startUp(journey == Journey.ONE_OFF ? -1 : 0, sim.getCurrentMillis());
		assertTrue(train.getIsOnRoute());
		int calls = 0;
		boolean open = false;
		final long[] warnings = new long[4];
		final MetroPid.Timetable timetable = new MetroPid.Timetable(sim);
		final long[] ids = Arrays.stream(platforms).mapToLong(Platform::getId).toArray();
		final Map<Long, Long> closingVisits = new HashMap<>();
		boolean sawClosedDoors = false;
		Service leaving = null;
		boolean handedOver = false;
		for (int i = 0; i < 4000 && train.getIsOnRoute(); i++) {
			advanceTrain(sim, siding, frames);
			final boolean opening = train.vehicleExtraData.getDoorMultiplier() > 0;
			if (open && !opening) calls++;
			open = opening;
			final Map<Long, List<Service>> boards = timetable.sample(ids);
			// Only the outbound train calls at North Melbourne. Watch the entire
			// handover and keep checking it while the train travels on to Flagstaff.
			final List<Service> north = boards.get(ids[1]);
			if (leaving == null && !north.isEmpty() && north.get(0).closingUntil > 0) leaving = north.get(0);
			if (leaving != null && (handedOver || north.isEmpty() || north.get(0).scheduled != leaving.scheduled)) {
				handedOver = true;
				if (journey == Journey.ONE_OFF) assertTrue(north.isEmpty());
				if (journey == Journey.FOLLOWING) {
					final Service next = north.get(0);
					assertEquals(leaving.destination, next.destination);
					assertEquals(leaving.scheduled + 180000, next.scheduled);
					assertEquals(0, next.closingUntil);
				}
			}
			for (long id : ids) {
				final List<Service> rows = boards.get(id);
				if (rows.isEmpty() || rows.get(0).dropOffOnly) continue;
				final Service first = rows.get(0);
				if (first.closingUntil > 0) {
					closingVisits.putIfAbsent(id, first.scheduled);
					if (sim.getCurrentMillis() >= first.closingUntil) sawClosedDoors = true;
				}
				if (Objects.equals(closingVisits.get(id), first.scheduled)) {
					assertTrue(first.closingUntil > 0, "Departing route reappeared at " + first.stops.get(0).name);
				} else {
					closingVisits.remove(id);
					assertEquals(0, first.closingUntil, "The warning followed a later service");
				}
			}
			if (calls == 4 && train.isMoving()) break;
			for (int j = 0; j < platforms.length; j++) {
				final List<Siding.Departure> atStop = new ArrayList<>();
				siding.collectDepartures(sim.getCurrentMillis(), platforms[j].getId(), 4, atStop);
				for (Siding.Departure departure : atStop) {
					if (departure.closingMillis > 0) {
						assertFalse(open);
						if (journey == Journey.RESTRICTED && j == 1) assertDropOffOnly(boards.get(ids[j]).get(0));
						if (calls == 4) assertEquals(repeat ? 0x0072AB : 0x824299, departure.stop.trip.route.getColor());
						assertEquals(calls == 4 ? 0 : calls - 1, j);
						assertSame(atStop.get(0), departure);
						assertEquals(Vehicle.DOOR_MOVE_TIME - warnings[calls - 1], departure.closingMillis);
						warnings[calls - 1] += 50;
					}
				}
			}
		}
		assertEquals(4, calls);
		if (journey == Journey.ONE_OFF || journey == Journey.FOLLOWING) assertTrue(handedOver);
		assertTrue(sawClosedDoors, "The warning must stay up through the closed-door interlock");
		for (int i = 0; i < calls; i++) assertEquals(Vehicle.DOOR_MOVE_TIME, warnings[i], "Stop " + i);
		sim.stop();
	}

	private static class SimClock extends Simulator {
		SimClock(Path save) {
			super("test", new String[]{"test"}, save, false);
			setCurrentMillis(NOW);
		}

		void advance(long millis) {
			setCurrentMillis(getCurrentMillis() + millis);
		}

		@Override
		public int matchMillis(long millis) {
			return Long.compare(getCurrentMillis(), millis);
		}
	}

	private static Platform[] generateJourney(Simulator sim, boolean repeat) {
		return generateJourney(sim, repeat, 50);
	}

	private static Platform[] generateJourney(Simulator sim, boolean repeat, int distance) {
		final Position yard = node(-30), exit = node(-10);
		sim.rails.add(Rail.newSidingRail(yard, Angle.E, exit, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
		final Siding siding = new Siding(yard, exit, 20, TRAIN, sim);
		siding.setVehicleCars(ObjectArrayList.of(new VehicleCar("test", 8, 3, -2, 2, 0, 0)));
		siding.setUnlimitedVehicles(true);
		sim.sidings.add(siding);
		final Platform a = platform(sim, 0, "Footscray");
		platform(sim, distance, "South Kensington");
		final Platform b = platform(sim, distance + 50, "North Melbourne");
		final Platform c = platform(sim, distance + 100, "Flagstaff");
		for (int x : new int[]{-10, 10, distance + 10, distance + 60}) {
			sim.rails.add(Rail.newRail(node(x), Angle.E, node(x == -10 ? 0 : x == 10 ? distance : x + 40), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TRAIN));
		}
		final Route out = route(sim, 0x0072AB, a, b, c);
		final Route back = route(sim, 0x824299, c, a);
		final Depot depot = new Depot(TRAIN, sim);
		depot.setUseRealTime(true);
		depot.setRepeatInfinitely(repeat);
		depot.getRealTimeDepartures().add((sim.getCurrentMillis() + 60000) % 86400000);
		depot.setCorners(yard, exit);
		depot.getRouteIds().add(out.getId());
		depot.getRouteIds().add(back.getId());
		sim.depots.add(depot);
		sim.sync();
		Depot.generateDepots(sim, ObjectArrayList.of(depot));
		for (int i = 0; i < 100 && depot.getLastGeneratedStatus() == Depot.GeneratedStatus.NONE; i++) {
			depot.tick();
			siding.tick();
		}
		assertEquals(Depot.GeneratedStatus.SUCCESSFUL, depot.getLastGeneratedStatus());
		return new Platform[]{a, b, c};
	}

	private static Position node(int x) {
		return new Position(x, 64, 0);
	}

	private static Platform platform(Simulator sim, int x, String name) {
		sim.rails.add(Rail.newPlatformRail(node(x), Angle.E, node(x + 10), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
		final Platform platform = new Platform(node(x), node(x + 10), TRAIN, sim);
		platform.setName("1");
		platform.setDwellTime(10000);
		sim.platforms.add(platform);
		final Station station = new Station(sim);
		station.setCorners(new Position(x - 1, 60, -1), new Position(x + 11, 70, 1));
		station.setName(name);
		sim.stations.add(station);
		return platform;
	}

	private static Route route(Simulator sim, int color, Platform... stops) {
		final Route route = new Route(TRAIN, sim);
		route.setName("Metro");
		route.setColor(color);
		for (Platform stop : stops) route.getRoutePlatforms().add(new RoutePlatformData(stop.getId()));
		sim.routes.add(route);
		return route;
	}
}
