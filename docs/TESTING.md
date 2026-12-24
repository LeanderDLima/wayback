# Testing on a real phone

The automated tests play the part of the sensors. These are the things only a real phone and a real
car park can show. Tick them off before calling a version stable.

## At home, with WAYBACK DEV

- [ ] Bench > WALK > SIMULATED GPS. Walk around the room. The distance changes with your steps.
- [ ] Bench > PLACE > 150 M, then find the hidden car by walking. No peeking at the distance.
- [ ] Bench > BREAK > RUN THE WHOLE STORY. The arrow goes out of focus and comes back.
- [ ] Bench > DATA > KILL THE APP with a car parked. Open it again. Nothing is lost.
- [ ] Bench > DATA > REMINDER IN 20 S, close the app, wait.
- [ ] Bench > Speed with the phone flat on a table. Redraws fall close to zero.
- [ ] Tilt and turn the phone slowly. The arrow answers at once, and the reflections slide over it.
- [ ] Settings > Cars: link something you own (earbuds work for a test). Switch it off: "Parked here?" appears. Tap it: one record.
- [ ] Same again with a car on record: nothing is replaced.
- [ ] Torch switches on and off, and goes out when you leave the app.
- [ ] Walk up to the car. The ring closes, the garage sign appears large, and the arrow is gone.
- [ ] Found it while far away asks before closing the record.
- [ ] Add the widget. Park, edit the level, press Found it: it follows each time.
- [ ] Settings > Getting back > Keep guiding. Park, wait 5 minutes, walk away, open the app, lock the phone: the distance counts down, and it stops at the car.
- [ ] In a dark room the torch button appears after a second or two.
- [ ] Tilt the phone each way. The bubble runs to the high side and the degrees look right.
- [ ] Park, then climb one or two floors. It says the car is about that far below you.
- [ ] Walk up to the car. The thud comes as the arrow lands on the tile, not before or after.
- [ ] Guide by touch with a poor signal feels clearly softer than with a good one, but you can still feel it.
- [ ] Park. A slide of glass swells out of the glass at the bottom, lets go, and can be read. It never gets in the way of the buttons.
- [ ] It melts back in, and its number is on the card a moment later, without a jump or a visible seam.
- [ ] Press Done and stay by the car. It says "Off you go", not "Arrived". Walk about 20 metres: the car turns into the arrow.
- [ ] Hold "That's my car". A drop falls from the dial into the slide, which then goes into the row on its edge. You feel the drop land and the glass clink.
- [ ] In the log, run a finger up and down. Each slide opens, rocks and rattles as you pass. Nothing opens until you tap. Holding near an end keeps the box moving.
- [ ] Guide by touch pulses on the way back without having been switched on, and the dial still clicks when no car is parked.
- [ ] The arrow's edges and tips are smooth, flat on a table and tilted.
- [ ] Take a photo of a real car park ticket in the garage details. Its code is read, or it says that it found none.
- [ ] Turn fast and stop. It must not overshoot the car.
- [ ] Hold "Take the position again", then Undo: the record is still there, with its old position.
- [ ] Set a parking end. The time shows on the main screen, and "I added 30 min" on the warning moves it.
- [ ] Settings > Guide by touch, then find the car without looking at the screen.

## Outside, with WAYBACK

- [ ] Park in the open. The position locks within about 15 seconds.
- [ ] Walk 100 m or more and follow the arrow back. Note how far off it was.
- [ ] Turn the phone through a full circle. No jump at north, no lag you notice.
- [ ] Do the same in landscape, on both sides.
- [ ] On a clear night with no car parked: turn to the moon. It is at the top of the dial, with the same face.
- [ ] Around sunset: the sun fades over about 25 minutes, then the moon appears if it is up.
- [ ] Walk while turning the phone. The arrow stays on the car.

## In a car park

- [ ] Underground: PARK with no signal. The level and notes save, and the screen says why there is no position.
- [ ] Multi-storey: the app never tells you a floor you did not type.
- [ ] Next to steel pillars: "Steel nearby" shows and the arrow holds steady.
- [ ] Take a photo of the pillar, then look at it on the way back.
- [ ] Walk from daylight into the garage. Weak, then counting steps, then lost, in that order.

## The phone itself

- [ ] Restart the phone with a car parked. The record and the reminder are still there.
- [ ] Take the location permission away while the arrow is showing. The garage details stay.
- [ ] Battery saver on. Positions may come slower, and the app should say so.
- [ ] TalkBack on: park, and find the way back.
- [ ] Largest font size.
- [ ] 30 minutes on screen: read the battery use in Android's settings.
- [ ] OLED: the arrow and level shift by a pixel or two each minute. Look for image retention after a long session.
