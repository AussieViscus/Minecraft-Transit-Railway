# Modern VLocity: model provenance and reconstruction notes

This addition represents a modern broad-gauge V/Line VLocity in purple PTV/V/Line livery, using JoTrain's supplied model and original texture identities. It has the enlarged-windscreen cab introduced with VL80. Set VL119 (2119 DMD, 2319 TM, 2219 DM), which VICSIG records entering service on 29 July 2024, supplies reference dimensions and modern capacities; the converted artwork is not presented as a verified visual replica of that particular set. The visual bogies are adapted to default MTR rails at the user's request; this does not make the interior an Albury standard-gauge variant. No buffet car is included.

## Published dimensions

| Feature | Published value | Reference |
| --- | --- | --- |
| DMD and DM length over pulling lines | 25.255 m each | Weekly Operational Notice 29/2024, page 11 |
| TM length over pulling lines | 24.710 m | Same notice |
| Three-car length | 75.220 m, sum of the above | Derived from the operating notice |
| Body width | 2.92 m | VLocity specifications; see source list |
| Bogie wheelbase | 2.600 m | Monash IRT report, printed page 8 / PDF page 18, Figure 5 |
| New wheel diameter | 0.940 m | Same bogie drawing |
| Saloon HVAC enclosure | 4.430 m long x 1.680 m wide x 0.540 m high | Noske-Kaeser RHKA 44-2B/1 drawing |
| Maximum service speed | 160 km/h | Operating notice and V/Line fleet information |

The operating notice lists DMD capacity as 64+2, DM as 72+2, and TM as 76+6. The adapted model matches those counts: 212 fixed seats and 10 folded seats, 222 total. Their placement is reconstructed, not copied from current production drawings. The shorter intermediate car is deliberate; the common shorthand of three identical 25.25 m cars is not used. The conversion scales each donor carriage envelope to the selected reference length and width; this is not an independent measurement of the prototype's coupler geometry.

## Exterior, interior and cab references

The Bombardier design team's VL80 project includes actual exterior/interior photographs and a detailed cab rendering. The enlarged windscreen, revised light housings, elongated crashworthy nose, cream interior, yellow rails, and purple/orange geometric seat fabrics informed this reconstruction. Photographs of newer VL111, VL113 and carriage 2101 were checked to avoid relying entirely on the 2019/2020 design presentation.

The main side panels are corrugated stainless steel around a dark window band. Purple geometric panels concentrate around the cab and carriage ends, with purple along the upper body and a yellow sill stripe. The nose has a yellow lamp brow, broad white panel below the windscreen, sloping black side lamp pods, exposed central coupler and lower skirt. Windows, door apertures and interior surfaces must be assessed from both inside and outside in game.

V/Line's fleet information describes the VL80-era design with 222 seats, two toilets including an accessible toilet, a quiet carriage and bicycle storage. The available official floor-plan PDFs cover units 00-75 and 76-79; neither is an exact drawing of VL119. A newer accessible area was also checked against an actual VL113 photograph. The three modeled carriages have distinct layouts: a DMD with a larger toilet enclosure and clear opposite bay, a TM with an accessible seating zone, and a DM with a smaller toilet enclosure. The donor's furnishings and upholstery are retained where possible; they are not claimed to reproduce every latest-production fitting.

The cab reconstruction uses a grey wraparound console, dark instrument panels, speedometer, pressure gauges, grouped annunciators, radio/control displays and driving controls. ATSB documents the combined power/brake controller: backwards for six power notches, centre for off, forwards for service braking, fully forwards for emergency braking. The resource pack uses MTR's existing control state for animation; it does not implement a separate clickable cab control system.

## Donor measurements, layout changes and limits

The source Blender scene was inspected directly. These measurements describe its mesh, not factory dimensions. Source coordinates use +X towards the front driving cab, Y across the carriage and Z upwards:

- The driving-car donor envelope runs approximately X=-12.454 to +11.122, with body sides at Y=+/-1.387. Passenger door meshes run X=7.051 to 8.033 and X=-11.655 to -10.673. After longitudinal scaling, their centres are approximately 3.83 m behind the nose and 1.38 m from the gangway end.
- The TM donor envelope runs approximately X=-35.141 to -12.353. Its door centres are approximately 1.40 m from either end after scaling. Door meshes, glass openings and their animation centres are exported from the same source positions.
- The donor saloon floor is approximately Z=1.078; the conversion raises/scales it to approximately 1.17 m above the rail reference. Repeated donor seat pitch is approximately 0.765 m in driving cars and 0.767 m in the TM, approximately 0.82 m and 0.83 m after conversion.
- The source has 66 fixed seats in each identical driving-car interior, 72 fixed seats in the TM, and 12 folded seats in the TM. The six tall supports in that bay are wheelchair supports/help points, not six additional seats. These counts were checked from connected mesh components and close renders.
- The DMD adaptation removes three rear seat pairs, adds one detailed pair in each forward luggage bay, and adds two folded seats opposite a larger closed toilet enclosure. It therefore has 64 fixed seats plus two folded seats. New front seats end at source X=6.797, before the passenger doorway begins at X=7.051. The rear toilet occupies approximately X=-10.495 to -7.800 and Y=-1.293 to +0.050; its opposite bay is kept clear.
- The DM adaptation reuses the donor's 36-seat bank on both sides, removes the central cabinet conflicting with those seats, and adds a smaller closed toilet enclosure and two opposite folded seats: 72+2. The TM similarly reuses its 38-seat bank on both sides, removes the conflicting central cabinet, and retains three folded seats per side: 76+6.
- Original seat topology, UVs and corner normals are preserved in these changes. Toilet enclosures and door outlines are new scenery with closed surfaces and donor interior finishes; the toilet rooms are not operable simulations. Folding seats are shown folded and are not separately interactive.

Overall height, bogie-centre spacing, detailed seat orientation, modern doorway widths and individual cab fittings follow the scaled donor/reconstruction rather than independently verified production dimensions. The opposite rear bay and the normal aisle must still be checked with Minecraft movement. No claim is made that the capacity-correct arrangement is the exact late-model factory layout.

Exterior photographs show amber dot-matrix destination text on black rectangles in the window band. Interior photographs show a shallow ceiling-mounted display housing. Exact display counts and longitudinal locations on VL119 were not established; display placement follows the requested functional arrangement. The official VL80-88 interactive tour was located but could not be inspected because the browser host was unavailable.

Static asset validation does not establish in-game rendering quality: test windows against signals, both door sides, interior/exterior backfaces, night lighting, destination updates, cab access, reversed running, and coupled three-car units in MTR.

The pack uses MTR's existing whole-consist direction conditions for headlights and tail lights. Those conditions can also illuminate intermediate cab ends in coupled sets; this resource-only addition does not change the mod's lighting logic.

## Supplied model provenance and attribution

The user supplied JoTrain's modern VLocity model as the base for the revised MTR conversion. The source archive contains `source/Vline Sketchfab.blend` and 17 texture files. The public listing's preview has the enlarged VL80+ windscreen and purple PTV livery; it is not the original smaller-windscreen cab. The prototype references above govern reference dimensions, carriage roles, operational details and remaining reconstruction work. The donor's exterior texture identities have been retained rather than replaced with asserted VL119-specific markings.

Model: [Australian V/Line VLocity DMU | Passenger Train](https://sketchfab.com/3d-models/vline-sketchfab-5188a6336a3c4458964f0d8101bed776)

Created by Joshua G (Jotrain) - [www.jotrain.com.au](https://www.jotrain.com.au/)

The [public model metadata](https://api.sketchfab.com/v3/models/5188a6336a3c4458964f0d8101bed776), checked on 7 December 2026, identifies the licence as [Sketchfab Free Standard](https://sketchfab.com/licenses), slug `free-st`. It lists publication on 19 December 2025 and an update on 9 July 2026. No semantic model version is supplied. The published asset reports 134,600 vertices, 245,836 faces, seven materials and sixteen textures; these are source-listing counts, not the converted game's asset counts.

The source model and its textures remain JoTrain's work under that licence. The MTR adaptation adds the game's carriage configuration, diesel audio reference, functional displays, cab animation and rail-width adjustments; this does not relicense the original artwork. The original archive and Blender source are kept outside the distributable resource-pack folder. Reference photographs are used for comparison and are not shipped as separate images.

The supplied exterior and interior atlases are mainly 4096 x 4096 pixels, with separate driving-car and intermediate-car maps, metallic/gloss/normal maps and an emissive light map. The conversion retains every RGB byte and the original UVs, while converting fractional window alpha to binary cutouts for MTR. Separate glazing meshes are omitted. This avoids tinted window faces writing opaque depth over signals; the windows consequently have no glass tint or reflections. Side display housings remain clear of the complete sliding-door sweep. The listing's description links to a Steam item that currently describes a different train, so that link is not used as this model's provenance.

## Sources

1. [MTM Weekly Operational Notice 29/2024](https://railsws.com.au/wp-content/uploads/2024/07/WON-29-2024.pdf), page 11: VL119 registration, car lengths, capacities and power.
2. [VICSIG VLocity fleet register](https://vicsig.net/passenger/rollingstock/railmotors/VLocity): carriage identities, delivery/service dates and livery.
3. [V/Line VLocity specifications](https://en.wikipedia.org/wiki/V/Line_VLocity): body width and background; secondary source, checked against operator and engineering material where available.
4. [Monash IRT report for V/Line, April 2016](https://corporate.vline.com.au/getattachment/News-Alerts/Media-Releases/Release-of-report-into-VLocity-wheel-wear-%281%29/Monash-IRT-Report-April-2016.pdf), Figure 5: bogie drawing with wheelbase and wheel diameter.
5. [Noske-Kaeser RHKA 44-2B/1 technical drawing](https://railway-news.com/wp-content/uploads/2017/03/DS-RHKA-44-2B1.pdf): VLocity saloon HVAC dimensions. Also listed on page 13 of the [2023 manufacturer brochure](https://nkrvnz.com/images/Noske_Rail_Brochure_November_2023_Digital.pdf).
6. [Bombardier VLocity VL80, Good Design](https://good-design.org/projects/bombardier-vlocity-vl80/): designer-supplied exterior, interior and cab references.
7. [V/LineCars: new VLocity cab design](https://www.vlinecars.com/2020/10/new-vlocity-train-cab-design.html): introduction of the VL80+ cab and restored DM toilet.
8. [V/Line onboard fleet information](https://www.vline.com.au/Fares-general-info/On-board): facilities and official virtual tours. [VL80-88 tour](https://my.matterport.com/show/?m=8pnrYexoz7b).
9. [Official units 00-75 passenger plan](https://cdn.vline.com.au/medialibraries/virtual-tours/train%20schematics/msr01858-vl-standard-customer.pdf) and [units 76-79 passenger plan](https://cdn.vline.com.au/medialibraries/virtual-tours/train%20schematics/msr01858-vl-76-79.pdf): relative layout references; both visually inspected, neither treated as a current VL119 production plan.
10. [New VL111 exterior](https://railgallery.wongm.com/vline-transfers/F161_1100.jpg.html), [VL113 accessible seating](https://railgallery.wongm.com/vline-carriage-interiors/G102_1038.jpg.html), and [carriage 2101 widened doorway](https://railgallery.wongm.com/vline-carriage-interiors/H112_9639.jpg.html): newer fleet photographic checks, Marcus Wong.
11. [Exterior destination display](https://railgallery.wongm.com/vline-bits/F159_5985.jpg.html) and [interior destination display](https://railgallery.wongm.com/vline-carriage-interiors/F159_6036.jpg.html): display appearance, Marcus Wong.
12. [ATSB investigation RO-2020-007](https://www.atsb.gov.au/investigations/ro-2020-007), "Train 8185 braking system" and Figure 18: power/brake controller operation and photograph.
13. [VL119 / carriage 2219, August 2024](https://www.railpictures.net/photo/863247/), Ian Green; [VL81 near side-on, October 2023](https://railgallery.wongm.com/vline-southern-cross/F160_5885.jpg.html), and [VL85 beside the original cab design](https://railgallery.wongm.com/vline-bits/F140_2754.jpg.html), Marcus Wong: additional modern-nose shape checks.

Research accessed December 2026. These sources document the prototype; the requested Class 802 TPE diesel audio is an intentional game-audio substitution, not a recording of a real VLocity.
