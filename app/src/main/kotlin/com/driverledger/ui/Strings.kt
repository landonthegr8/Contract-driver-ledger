package com.driverledger.ui

/**
 * Every word the driver reads.
 *
 * Kept in one place so the whole voice of the app can be read at once, and so
 * that nothing says more than it can do. Two rules were applied throughout:
 *
 *  - Nothing claims to know something it only guessed. Where a figure rests on
 *    an assumption, the wording says so ("using the figure you entered").
 *  - Nothing claims a connection to a delivery platform, because there is
 *    none.
 */
object Strings {

    const val APP_NAME = "Contract Driver Ledger"

    // --- navigation ---
    const val TAB_DASHBOARD = "Today"
    const val TAB_RECORDS = "Records"
    const val TAB_FUEL = "Fuel"
    const val TAB_SETTINGS = "Setup"

    // --- dashboard ---
    const val DASHBOARD_TITLE = "Today"
    const val NET_PROFIT = "Kept after costs"
    const val NET_PROFIT_HELP =
        "What you earned, less the fuel and the running costs of your car."
    const val GROSS_EARNINGS = "Paid to you"
    const val OFFERED_PAY = "Offered"
    const val OVERHEAD = "Cost to earn it"
    const val PER_HOUR = "An hour"
    const val PER_MILE = "A mile"
    const val MILES = "Miles"
    const val TRIPS = "Trips"
    const val ACCEPTANCE = "Offers taken"
    const val NO_RECORDS_YET = "Nothing recorded yet"
    const val NO_RECORDS_BODY =
        "Record an offer and it will show up here. You can fill in the pay and " +
            "mileage afterwards."
    const val START_SHIFT = "Start shift"
    const val END_SHIFT = "End shift"
    const val SHIFT_RUNNING = "Shift running since"
    const val END_SHIFT_TITLE = "Ending your shift"
    const val FIELD_HOME_MILES = "Miles driving home"
    const val HOME_MILES_HINT = "Leave blank to not count it"
    const val HOME_MILES_HELP =
        "Only you can say whether the run home is part of the job.\n\n" +
            "Leave it blank if you think of it as ordinary commuting, or if you are not " +
            "going straight home — stopping for groceries or picking someone up makes " +
            "that driving nothing to do with the work.\n\n" +
            "If you did detour, you can enter just the part that was the direct route " +
            "home. Whatever you enter is costed for fuel and wear like any other mile; " +
            "whatever you leave out is left out completely."
    const val FIELD_OFFTRIP_MILES = "Miles no trip covered"
    const val OFFTRIP_MILES_SHORT = "The run out, repositioning, waiting about"
    const val OFFTRIP_MILES_HELP =
        "Miles you drove while logged on that are not on any trip: the run out to " +
            "where the work is, moving between zones, and cruising while you wait for " +
            "an offer.\n\n" +
            "They cost you fuel and wear like every other mile, and until now there was " +
            "nowhere to put them — the only option was to bury them in the first trip's " +
            "mileage to the pickup, which makes that one trip look worse than it was and " +
            "every other trip look better.\n\n" +
            "Unlike the drive home, this is not a judgement call. You drove them because " +
            "of the work, during the time you marked as working. Leave it blank if you " +
            "did not drive any, or did not keep track."
    const val COST_OF_DRIVING_HOME = "Driving home"
    const val RECORD_OFFER = "Record an offer"
    const val ADD_FUEL = "Add fuel"
    const val PERIOD_TODAY = "Today"
    const val PERIOD_WEEK = "This week"
    const val PERIOD_MONTH = "This month"
    const val PERIOD_ALL = "All time"
    const val HOURS_FROM_SHIFTS = "From your recorded shifts, waiting time included"
    const val HOURS_FROM_TRIPS = "From time on trips only, as no shift was recorded"
    const val HOURS_NONE = "No times recorded yet"
    const val MILES_OVER_OFFER = "Further than the offers claimed"

    // --- records ---
    const val RECORDS_TITLE = "Every record"
    const val FILTER_ALL = "All"
    const val FILTER_COMPLETED = "Finished"
    const val FILTER_DECLINED = "Declined"
    const val FILTER_NEEDS_ATTENTION = "Needs filling in"
    const val NEEDS_ATTENTION_BADGE = "Needs filling in"

    // --- trip form ---
    const val NEW_TRIP_TITLE = "Record an offer"
    const val EDIT_TRIP_TITLE = "Edit this trip"
    const val FIELD_SERVICE = "Platform"
    const val FIELD_STATUS = "What happened"
    const val FIELD_OFFERED_PAY = "Pay offered"
    const val FIELD_OFFERED_MILES = "Miles the offer claimed"
    const val FIELD_OFFERED_MINUTES = "Minutes the offer claimed"
    const val OFFERED_MINUTES_SHORT = "Leave blank if it did not say"
    const val OFFERED_MINUTES_HELP =
        "The second thing an offer claims, after the money: how long it says the job " +
            "will take.\n\n" +
            "It is worth writing down because it is often badly wrong, and in one " +
            "direction. A batch of twenty-five parcels billed as an hour and three " +
            "quarters that takes you three hours is not a rounding error — whatever it " +
            "paid, your real rate is 58% of the one the offer implied.\n\n" +
            "Nothing is costed from this and no total is built on it. It is kept so the " +
            "claim can be held against what actually happened, the same way the offer's " +
            "mileage already is. Your spreadsheet shows both, side by side, along with " +
            "the hourly rate the offer implied and the one you really got."
    const val FIELD_BASE_PAY = "Base pay received"
    const val FIELD_TIPS = "Tip"
    const val FIELD_INCENTIVES = "Bonus or promotion"
    const val FIELD_PICKUP_MILES = "Miles driving to the pickup"
    const val FIELD_ACTUAL_MILES = "Miles from pickup to the customer"
    const val FIELD_RETURN_MILES = "Miles driving away afterwards"
    const val DRIVING_SECTION = "The driving"
    const val DRIVING_HELP =
        "All three legs cost you fuel and wear, but a platform only ever pays for " +
            "the middle one. Recording the other two is the difference between what " +
            "an offer looks like and what it was.\n\n" +
            "Count each mile once. If the drive away doubles as the drive to your next " +
            "pickup, put it on one trip or the other, not both."
    const val PICKUP_HINT = "From wherever you were — home, a waiting zone, the last drop"
    const val RETURN_HINT = "Back to a store, back to your zone, or home at the end"
    const val DELIVERY_HINT = "The leg the offer's mileage is about"
    const val ALL_MILES = "All miles driven"
    const val UNPAID_MILES = "Miles nobody paid for"
    const val UNPAID_SHARE = "Share of driving unpaid"
    const val UNPAID_HELP =
        "The drive to the pickup plus the drive away, as a share of everything you " +
            "drove. Platforms pay for none of it."
    // --- vehicles ---
    const val VEHICLES_TITLE = "Your vehicles"
    const val VEHICLES_INTRO =
        "The cars you work in. Each one keeps its own fuel economy, worked out from " +
            "your fill-ups, so changing car does not quietly cost you the right " +
            "figures.\n\n" +
            "No plate, no VIN, no insurance number. None of it is needed to work out " +
            "what a mile costs you, so none of it is asked for or kept."
    const val ADD_VEHICLE = "Add a vehicle"
    const val EDIT_VEHICLE_TITLE = "Edit this vehicle"
    const val VEHICLE_LABEL = "What you call it"
    const val VEHICLE_LABEL_HELP = "Anything you will recognise: \"the Corolla\", \"the truck\""
    const val VEHICLE_LABEL_NEEDED = "Give it a name so you can tell them apart"
    const val VEHICLE_FUEL_UNIT = "How you buy fuel"
    const val VEHICLE_STATED_MPG = "Miles per gallon you expect"
    const val VEHICLE_STATED_MPG_SHORT = "Use the city figure, not highway"
    const val VEHICLE_TANK_SHORT = "Optional. Only used to catch a mis-typed fill-up"
    const val VEHICLE_STATED_MPG_HELP =
        "The factory figure is a good starting point if you know it — but use the " +
            "city number, not the combined or highway one. Delivery work is city " +
            "driving, and the highway figure would flatter your costs from day one.\n\n" +
            "Only used until the app has measured the real figure from two of your own " +
            "fill-ups. Leave it blank if you would rather wait for the measured one."
    const val VEHICLE_TANK_SIZE = "Size of the fuel tank"
    const val VEHICLE_TANK_HELP =
        "Optional, and it does not change any cost: what a mile costs you is the " +
            "price of a gallon divided by your miles per gallon, and the size of the " +
            "tank is in neither.\n\n" +
            "What it does is catch a typo. If your tank holds 18.8 and a fill-up says " +
            "88, or 1.88, one of the numbers is wrong — and a mis-typed quantity is " +
            "the one mistake in this app that gives you a confidently wrong answer " +
            "instead of a missing one. It would multiply or divide your fuel cost on " +
            "every trip by ten and nothing on screen would look odd.\n\n" +
            "Leave it blank and everything still works. The app also checks for an " +
            "economy no car gets, which catches the same typo a fill-up later."
    const val VEHICLE_TANK_TOO_SMALL = "A tank has to hold more than nothing"
    const val VEHICLE_TANK_NOT_A_NUMBER = "That is not an amount of fuel"
    const val VEHICLE_MEASURED_MPG = "Measured from your fill-ups"
    const val VEHICLE_NOT_MEASURED_YET = "Not yet — needs two fill-ups"
    const val VEHICLE_TANK_UNKNOWN = "Not recorded"
    const val FUEL_NO_MILEAGE_HEADING = "Why this one did not measure"
    const val FUEL_OVER_TANK_WARNING =
        "That is more than the tank holds. Check the quantity against the pump — a " +
            "mis-typed quantity throws your fuel cost out on every trip."
    const val VEHICLE_IS_DEFAULT = "Chosen by default on a new record"
    const val VEHICLE_DEFAULT_LABEL = "Use this one by default"
    const val VEHICLE_DEFAULT_HELP =
        "New trips and fill-ups open with this vehicle already chosen. One vehicle " +
            "is always the default, and with only one car it is that one."
    const val VEHICLE_ON = "In use"
    const val VEHICLE_OFF = "Not in use"
    const val VEHICLE_OFF_HELP =
        "Turning it off takes it off new trips and fill-ups and keeps every one you " +
            "already recorded. There is no delete, because a receipt naming a vehicle " +
            "that had been removed would have nothing to show you."
    const val VEHICLE_TURNED_OFF = "Not in use"
    const val VEHICLE_NO_IDENTIFIERS =
        "This app never asks for a plate, a VIN or an insurance number, and has " +
            "nowhere to put one."

    // --- shop and deliver ---
    const val SHOPPING_SECTION = "If you shopped for it"
    const val SHOPPING_HELP =
        "Some DoorDash and Spark orders are not just a delivery: you go in and shop " +
            "the list first, and the offer pays one figure for both halves of the " +
            "work. Fill this in and the time in the store counts as working time.\n\n" +
            "Leave it all blank for an ordinary delivery. Nothing here changes what " +
            "the trip paid — it changes how long the job really took, which is what " +
            "makes a shop order comparable to any other.\n\n" +
            "The item count is what tells a forty-item order for twenty dollars apart " +
            "from a four-item order for twenty dollars. Nothing else in these records " +
            "would."
    const val FIELD_SHOPPING_STARTED_AT = "When you walked into the store"
    const val FIELD_LEFT_STORE_AT = "When you left the store"
    const val FIELD_ITEM_COUNT = "Items on the list"
    const val SHOPPING_STARTED_HINT = "Leave blank if this was just a delivery"
    const val LEFT_STORE_HINT = "Leave blank and the shopping is counted to the end of the trip"
    const val ITEM_COUNT_HINT = "How many items you had to find"
    const val SHOPPING_TIME = "Time in the store"
    const val SHOPPING_PER_ITEM = "Seconds an item"

    // --- recording a drive ---
    const val RECORD_DRIVE = "Record this drive"
    const val RECORD_DRIVE_HELP =
        "Your phone measures the distance while you drive, so you do not have to " +
            "read it off the dashboard afterwards.\n\n" +
            "Start it when you pull away and stop it when you arrive. A notice stays " +
            "on screen the whole time it is running, so it can never be measuring " +
            "without you knowing.\n\n" +
            "It reads the speed from your phone's GPS rather than working out how " +
            "far apart its positions were. That matters: comparing positions counts " +
            "the way a stationary phone's reported position wanders as if it were " +
            "driving, and an earlier version of this app read 40% OVER on a real " +
            "25-mile drive because of it. Reading the speed is unaffected by that, " +
            "and a parked car reports no speed at all.\n\n" +
            "The figure is still yours to accept or change, and Setup has a screen " +
            "for checking it against your own odometer.\n\n" +
            "Nowhere you have been is saved. The app keeps the distance, not the route."
    const val RECORD_WHICH_LEG = "Which drive is this?"

    // The names of the legs themselves are the one exception to everything the
    // driver reads living in this file: they are in DriveLeg, in :core, because
    // the exported spreadsheet labels the same four legs and a second copy of
    // the names here would drift from that one without anything failing.
    const val RECORDING_NOW = "Recording"
    const val RECORDING_WAITING = "Waiting for a GPS signal"
    const val STOP_RECORDING = "Stop and use this"
    const val MEASURED_TITLE = "Measured drive"
    const val MEASURED_DOUBTFUL =
        "This measurement is not worth trusting. Too few positions came through, or " +
            "too many had to be thrown away. Check it against your dashboard before " +
            "you keep it."
    const val USE_THIS_FIGURE = "Put it in"
    const val DISCARD_FIGURE = "Throw it away"
    const val MEASURED_BADGE = "Measured"

    const val FIELD_VEHICLE = "Vehicle"
    const val FIELD_NOTES = "Note to yourself"
    const val FIELD_OFFERED_AT = "When the offer came in"
    const val FIELD_COMPLETED_AT = "When you finished"
    const val OPTIONAL_HINT = "Leave blank if you do not know yet"
    const val STILL_NEEDED = "Still needed:"
    // --- recording a whole shift ---
    const val SHIFT_RECORDING = "Measuring since you started"
    const val SHIFT_RECORDING_HELP =
        "When you start a shift the phone begins measuring, and it keeps going until " +
            "you end it — whether or not you have an offer yet.\n\n" +
            "That matters because the drive out to where the work is, moving between " +
            "zones and cruising while you wait are all real miles that cost you real " +
            "fuel, and they belong to no trip. They used to have nowhere to go.\n\n" +
            "If an offer comes in while you are driving, open the trip and the record " +
            "panel will offer you the miles measured so far for the drive to the " +
            "pickup. Taking them leaves the rest on the shift and the measuring carries " +
            "straight on.\n\n" +
            "It samples far less often than recording a single leg does, to spare the " +
            "battery — but twelve hours of GPS is twelve hours of GPS, so expect to " +
            "want a charger in the car."
    const val SHIFT_RECORDING_OFF = "Not measuring this shift"
    const val USE_SHIFT_MILES = "Use the %s measured since you started"
    const val SHIFT_MILES_NONE = "Nothing measured on this shift yet"

    // --- how to use this ---
    const val HOWTO_TITLE = "How to use this"
    const val HOWTO_INTRO =
        "In the order you will actually do it. The first four take about five minutes " +
            "and you only do them once."

    const val HOWTO_SETUP_HEADING = "Before your first shift"

    const val HOWTO_1_TITLE = "1. Tell it about your car"
    const val HOWTO_1_BODY =
        "Setup → Your vehicles. Give it a name, the miles per gallon you expect, and " +
            "the size of the tank if you know it.\n\n" +
            "Use the CITY figure for the mpg, not the combined or highway one — " +
            "delivery work is city driving, and the highway number would make your " +
            "costs look better than they are from day one. It is only used until the " +
            "app has measured your real economy from two fill-ups."

    const val HOWTO_2_TITLE = "2. Set what your car costs to run"
    const val HOWTO_2_BODY =
        "Setup → Running costs. The app starts with rough placeholder numbers, and " +
            "they are almost certainly not yours. Insurance, maintenance, tyres, " +
            "depreciation.\n\n" +
            "This is the difference between knowing what you earned and knowing what " +
            "you kept. Every \"What's this?\" on that screen explains what the figure " +
            "means and how it is charged."

    const val HOWTO_3_TITLE = "3. Turn off the platforms you do not work"
    const val HOWTO_3_BODY =
        "Setup → Platforms you work. The app ships with eleven. Turn off the ones you " +
            "never use and they stop cluttering the list when you record an offer.\n\n" +
            "Add any it has never heard of. Nothing is ever deleted, so a platform you " +
            "turn off keeps every trip you already recorded for it."

    const val HOWTO_4_TITLE = "4. Check the mileage measuring"
    const val HOWTO_4_BODY =
        "Setup → Check the mileage measuring. Drive ten miles or more with it running, " +
            "then put in what your odometer or trip meter said.\n\n" +
            "Do this before you rely on a measured figure for anything. An earlier " +
            "version of this app read 40% over on a real drive and the only reason " +
            "anybody found out was a check like this one. A few per cent either way is " +
            "fine; a long reading is not, and means the measuring should not be trusted " +
            "on that phone."

    const val HOWTO_SHIFT_HEADING = "Every time you work"

    const val HOWTO_5_TITLE = "5. Press Start shift when you set off"
    const val HOWTO_5_BODY =
        "Today → Start shift. This does two things: it starts the clock that your " +
            "hourly figures are worked out from, and it starts measuring your mileage " +
            "— before you have an offer, because the drive out to where the work is " +
            "costs you fuel just the same.\n\n" +
            "A notice stays on screen the whole time it is measuring. Expect to want a " +
            "car charger."

    const val HOWTO_6_TITLE = "6. Record each offer as it comes in"
    const val HOWTO_6_BODY =
        "Today → Record an offer. Three things matter at the time: which platform, " +
            "when it came in, and what it offered. That is a few seconds at a red " +
            "light.\n\n" +
            "Everything else can wait. Record the ones you TURN DOWN as well — they are " +
            "what make an acceptance rate mean anything, and they cost you nothing to " +
            "decline."

    const val HOWTO_7_TITLE = "7. Fill in the rest when you can"
    const val HOWTO_7_BODY =
        "What it really paid. How far you actually drove — all three legs, because a " +
            "platform only pays for the middle one. The minutes the offer claimed, if " +
            "you want to see how far off it was.\n\n" +
            "If an offer came in while you were already driving, the record panel " +
            "offers you the miles measured since the shift started. Say which drive " +
            "they belong to and take them — usually the run to the pickup. Nothing here " +
            "is required, and a blank stays unknown rather than becoming a zero."

    const val HOWTO_8_TITLE = "8. If the job falls apart"
    const val HOWTO_8_BODY =
        "Two buttons on the trip. Terminate with no pay is when it is simply over and " +
            "you keep whatever you have. Terminate with return is when the items go " +
            "back to the store, which pays the base, takes the tip, and costs you the " +
            "unpaid drive back — so record that drive before you forget it.\n\n" +
            "Either way the trip stays in your records. You drove the miles whatever " +
            "came of it."

    const val HOWTO_9_TITLE = "9. Every fill-up, with the odometer"
    const val HOWTO_9_BODY =
        "Fuel → the + button. Price on the pump, how much went in, and the odometer " +
            "reading.\n\n" +
            "The odometer is the one that matters. Two full tanks with odometer " +
            "readings is what lets the app work out what fuel really costs you a mile, " +
            "instead of using the figure you guessed."

    const val HOWTO_10_TITLE = "10. End the shift when you are done"
    const val HOWTO_10_BODY =
        "Today → End shift. It asks two things, and they are different in kind.\n\n" +
            "Miles driving home is a judgement only you can make — leave it blank if " +
            "you think of it as commuting. Miles no trip covered is not a judgement, " +
            "and the app fills it in from what it measured if you let it."

    const val HOWTO_AFTER_HEADING = "Afterwards"

    const val HOWTO_11_TITLE = "11. Read the figures"
    const val HOWTO_11_BODY =
        "Today shows what you kept after costs, not just what you were paid, and will " +
            "switch between today, this week, this month and all time.\n\n" +
            "Anything the app could not work out shows as a dash with a reason, never " +
            "as a zero. A dash means it does not know; a zero would be a claim."

    const val HOWTO_12_TITLE = "12. Export, and treat it as your backup"
    const val HOWTO_12_BODY =
        "Setup → Your data → Export. Every record and every figure, in a spreadsheet " +
            "that opens anywhere.\n\n" +
            "There is no cloud copy of any of this. If the phone goes in a puddle, the " +
            "export is what you have. Do it every week or two.\n\n" +
            "Be clear-eyed about what it is: a complete record you can read, not a " +
            "one-press restore. Bringing it back in gives you the trips, not the fuel " +
            "receipts, shifts or costs."

    const val HOWTO_WONT_HEADING = "What it will not do"
    const val HOWTO_WONT_BODY =
        "It will not read your trips off DoorDash or Spark. No platform offers a " +
            "documented way to do that, and anything claiming otherwise is reading your " +
            "screen, holding your password, or guessing. This app has no internet " +
            "permission at all, so it could not send your records anywhere even if it " +
            "were asked to.\n\n" +
            "It will not tell you whether a particular offer is worth taking. It tells " +
            "you what the last hundred were worth once everything was paid for, which " +
            "is the part nobody else will tell you."

    const val HOWTO_OPEN = "How to use this"

    // --- checking the measuring ---
    const val CHECK_TITLE = "Check the mileage measuring"
    const val CHECK_INTRO =
        "Drive somewhere you can read a real figure off the car, with this running, " +
            "and then put that figure in. It is the only way to find out whether the " +
            "miles this app measures mean anything."
    const val CHECK_HELP =
        "This records nothing against your work. It is attached to no trip and no " +
            "shift, it never appears in a mileage total, and you can delete any of it.\n\n" +
            "USE A LONG DRIVE. The same hundred feet of error is a fifth of half a mile " +
            "and nothing at all of twenty miles, so a short hop will tell you the app is " +
            "terrible when it is not. Ten miles or more is worth something.\n\n" +
            "READING SHORT IS EXPECTED. A curved road measured as a series of straight " +
            "lines comes out short, and positions that look like noise are thrown away " +
            "rather than counted, which comes out shorter still. A few per cent under is " +
            "the design working as intended.\n\n" +
            "READING LONG IS THE PROBLEM. It means movement is being counted that did " +
            "not happen, which would inflate your mileage deduction with distance you " +
            "never drove. That is the direction that gets a person in trouble rather " +
            "than merely out of pocket, and it is the reason this screen exists."
    const val CHECK_START = "Start measuring"
    const val CHECK_STOP = "Stop"
    const val CHECK_MEASURED = "The phone made it"
    const val CHECK_ACTUAL = "What the car said"
    const val CHECK_ACTUAL_HINT = "Trip meter or odometer, in miles"
    const val CHECK_SAVE = "Save this check"
    const val CHECK_NONE_YET = "No checks yet"
    const val CHECK_NONE_YET_BODY =
        "Until somebody drives with this and writes down what the car said, nobody " +
            "knows whether the measuring is any good — including the app."
    const val CHECK_OVERALL = "Across every check"
    const val CHECK_READS_SHORT = "reads short"
    const val CHECK_READS_LONG = "reads LONG — tell me about this"
    const val CHECK_EXACT = "exact"
    const val CHECK_CONCERNING =
        "Worth looking at. Short by more than a tenth costs you real deduction over a " +
            "year; anything over at all is counting movement that did not happen."

    // --- terminating a job part way through ---
    const val TERMINATE_SECTION = "If the job falls apart"
    const val TERMINATE_HELP =
        "Two different things, and the difference is not only the money.\n\n" +
            "TERMINATE, NO PAY is when something anomalous happens and the job is simply " +
            "over. You usually get to keep whatever small thing you have, so there is no " +
            "drive back to anywhere, and there is no pay.\n\n" +
            "TERMINATE WITH RETURN is when the items have to go back to the store. That " +
            "pays the base and takes the tip away — and it costs you the drive back, " +
            "which nobody pays for at all. The app asks about those miles straight away, " +
            "because when you press the button you have not driven them yet and they are " +
            "the easiest miles in this job to forget.\n\n" +
            "Either way the trip stays in your records. The driving was real and the time " +
            "was real, whatever came of it."
    const val TERMINATE_NO_PAY = "Terminate — no pay"
    const val TERMINATE_WITH_RETURN = "Terminate with return — base pay only"
    const val TERMINATE_NO_PAY_TITLE = "Terminate this job?"
    const val TERMINATE_NO_PAY_BODY =
        "The job ends here and nothing was paid for it."
    const val TERMINATE_RETURN_TITLE = "Terminate and return the items?"
    const val TERMINATE_RETURN_BODY =
        "The job ends here. The base pay stands; the tip does not."
    const val TERMINATE_RETURN_DRIVE =
        "You still have to get these back to the store. That drive is unpaid and it is " +
            "about to happen, so record it or put the miles in before you forget it."
    const val TERMINATE_KEEPS_RECORD =
        "The trip stays in your records either way. You drove the miles and you spent " +
            "the time, whatever came of it."
    const val TERMINATE_CONFIRM = "Terminate"
    const val TERMINATED_LABEL = "How it ended"

    const val SAVE = "Save"
    const val CANCEL = "Cancel"
    const val DELETE = "Delete"
    const val UNDO = "Undo"
    const val EDIT = "Edit"
    const val CLOSE = "Close"
    const val BACK = "Back"

    // --- fuel form ---
    const val FUEL_TITLE = "Fuel"
    const val NEW_FUEL_TITLE = "Add a fuel purchase"
    const val EDIT_FUEL_TITLE = "Edit this fuel purchase"
    const val FIELD_PRICE_PER_UNIT = "Price on the pump"
    const val FIELD_VOLUME = "How much went in"
    const val FIELD_ODOMETER = "Odometer now"
    const val FIELD_RECEIPT_TOTAL = "Receipt total"
    const val FIELD_RECEIPT_TOTAL_HINT = "Leave blank to work it out from price and quantity"
    const val FIELD_PAYMENT_LABEL = "Paid with"
    const val FIELD_PAYMENT_LABEL_HINT =
        "A name you will recognise, such as \"Visa ...4821\". Never a full card number."
    const val FIELD_FILLED_TANK = "Filled the tank right up"
    const val FILLED_TANK_HELP =
        "Fuel economy can only be measured between two full tanks, so this matters."
    const val FUEL_NEEDS_TWO =
        "Add one more full fill-up and the app can measure your real fuel economy."
    const val MEASURED_MPG = "Measured"
    const val ROLLING_MPG = "Your average so far"

    // --- costs ---
    const val SERVICES_TITLE = "Platforms you work"
    const val SERVICES_INTRO =
        "Your list, not a fixed menu. Add a platform this app has never heard " +
        "of, correct a name that came in wrong, or turn one off for a while. " +
        "Turning one off hides it when recording a trip and keeps every trip " +
        "you already put in."
    const val ADD_SERVICE = "Add a platform"
    const val EDIT_SERVICE_TITLE = "Edit this platform"
    const val SERVICE_NAME = "Name"
    const val SERVICE_NAME_HELP = "Spelled the way you want to see it in your export"
    const val SERVICE_NAME_NEEDED = "Give it the name you know it by"
    const val SERVICE_NO_TRIPS = "No trips recorded for this one yet"
    const val SERVICE_TURNED_OFF = "Turned off. Hidden on new trips; history kept."
    const val SERVICE_ON = "Shows up when you record a trip"
    const val SERVICE_OFF = "Hidden when you record a trip"
    const val SERVICE_OFF_HELP =
        "Turning it off changes no figure and loses no trip. Use it for a " +
        "platform you have stopped working, or have not worked in months."
    const val SERVICE_RENAME_HELP =
        "Renaming is safe: a trip remembers which platform it was by an " +
        "internal id, never by the name, so every trip you have already " +
        "recorded follows the new spelling, and no total moves."

    const val COSTS_TITLE = "Running costs"
    const val COSTS_INTRO =
        "These are what it costs to run your car, beyond fuel. The app starts with " +
            "rough placeholders; change them to your own numbers."
    const val COST_PER_MILE = "For every mile"
    const val COST_PER_HOUR = "For every hour"
    const val COST_PER_TRIP = "For every trip"
    const val COST_STANDING = "Standing charge"
    const val COST_STANDING_HELP =
        "A bill you pay whether you drive or not, such as insurance. It is shared " +
            "across the trips in its period, so a share settles down as the period fills up."
    const val ADD_COST = "Add a cost"

    // --- data ---
    const val DATA_TITLE = "Your data"
    const val EXPORT_TITLE = "Export a spreadsheet"
    const val EXPORT_BODY =
        "Writes every record and every figure to a spreadsheet file you choose. " +
            "Opens in Excel, Google Sheets, LibreOffice and Numbers."
    const val EXPORT_BUTTON = "Export"
    const val IMPORT_TITLE = "Import from a file"
    const val IMPORT_BODY =
        "If a platform lets you download your own trips as a CSV file, you can bring " +
            "it in here. You choose the file and match up the columns, and you see what " +
            "was read before anything is saved."
    const val IMPORT_BUTTON = "Choose a file"
    const val IMPORT_CONFIRM = "Save these trips"
    const val NO_INTEGRATIONS_TITLE = "Why there is no automatic sync"
    const val NO_INTEGRATIONS_BODY =
        "No delivery platform offers drivers a documented way for an app to read their " +
            "trips. Anything claiming otherwise is either reading your screen, holding " +
            "your password, or guessing. Contract Driver Ledger does none of those: it has no " +
            "internet permission at all. Entering an offer takes a few seconds, and " +
            "importing a file you downloaded yourself does the rest."
    const val DELETE_ALL = "Delete every record"
    const val DELETE_ALL_CONFIRM =
        "This deletes every trip, fuel purchase and shift, for good. Export first if " +
            "you want to keep a copy. Type DELETE to confirm."

    // --- confirmations and errors ---
    const val CONFIRM_DELETE_TRIP_TITLE = "Delete this trip?"
    const val CONFIRM_DELETE_TRIP_BODY =
        "It comes out of all your totals. You can undo this straight away."
    const val CONFIRM_DELETE_FUEL_TITLE = "Delete this fuel purchase?"
    const val CONFIRM_DELETE_FUEL_BODY =
        "Your fuel cost per mile will be worked out again without it."
    const val CONFIRM_DISCARD_TITLE = "Throw away your changes?"
    const val CONFIRM_DISCARD_BODY = "What you have typed on this screen will be lost."
    const val DISCARD = "Throw away"
    const val KEEP_EDITING = "Keep editing"
    const val COULD_NOT_READ = "Your records could not be read"
    const val TRY_AGAIN = "Try again"

    // --- shared ---
    const val NOT_KNOWN = "—"
    const val WHATS_THIS = "What's this?"
}
