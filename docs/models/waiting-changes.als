/*
 * waiting-changes.als — Alloy 6 model of changes to a posted story that wait
 * for the Update button.
 *
 * Agreed 2027-01-02: the stamp changes alone, taking a story back keeps the
 * newest words, and phone and laptop share one waiting version. That is the
 * model with all three switches below left off. tests/waiting-changes.test.js
 * holds the site to it, one test per property; PostingTest.kt the phone.
 *
 * Run 2027-01-02 in Alloy 6.2.0 (scope 4, 9 steps; files: scope 3, 8 steps):
 * the six checks hold, the four runs are possible, and each of the three
 * other rules fails the check written for it, as intended.
 *
 * In the code: `waiting` and `waiting_at` beside the story's own row
 * (db/migrations/009), changed only through src/lib/server/stories.js. What a
 * save was based on is one time, the newest `updatedAt` of the two.
 *
 * The site keeps the changes beside what readers see, as the story's WAITING
 * version.
 *
 *  - `live` is what is posted, or the draft itself while it is a draft.
 *  - `waiting` is at most one version, only ever beside a posted story.
 *  - Typing saves itself: into `live` for a draft, into `waiting` once posted.
 *  - Only pressing Post or Update changes what readers get.
 *  - Every save says what it was based on. If the story has moved on since,
 *    the save is refused and the author chooses (as drafts do today).
 *  - Files used only by `waiting` are restricted, like a draft's (media.als).
 *
 * Three rules were the owner's to choose. Each is a switch here: the atom is
 * there when the OTHER way is chosen, so the checks can show what it costs.
 *
 *  1. StampCarries   Changing who sees a story also sends its waiting words.
 *                    Without it, the stamp changes alone and the words wait.
 *  2. TakeBackOld    Taking a story back keeps the words readers had, and
 *                    drops the waiting ones. Without it, the newest are kept.
 *  3. OwnCopies      Phone and laptop each keep their own waiting version.
 *                    Without it, there is one, and either can pick it up.
 */
module waiting_changes

abstract sig Audience {}
one sig Nobody, Members, Everyone extends Audience {}   -- Nobody: a draft

abstract sig Device {}
one sig Laptop, Phone extends Device {}

sig Media {}
sig Version { files: set Media }      -- one state of the story's words and pictures

lone sig StampCarries, TakeBackOld, OwnCopies {}

one sig Story {
  var live: one Version,
  var waiting: Device -> lone Version, -- with one shared version, both devices map to it
  var aud: one Audience
}

-- What each device has on its screen, and what the site had when it last read or saved.
var sig Typed in Version {}           -- typed by the author at some point
var sig Pressed in Version {}         -- was on screen when Post or Update was pressed
var sig Dropped in Version {}         -- the author chose to let it go
var sig Read in Version {}            -- some reader has been served it
var sig GotFile in Media {}           -- someone who is not the author has been served it
one sig Desk {
  var screen: Device -> one Version,
  var baseLive: Device -> one Version,
  var baseWaiting: Device -> lone Version,
  var saved: set Device                -- nothing on this screen is unsaved
}

fun mine[d: Device]: lone Version { Story.waiting[d] }
fun newest[d: Device]: one Version { some mine[d] implies mine[d] else Story.live }
pred posted { Story.aud != Nobody }
pred upToDate[d: Device] { Desk.baseLive[d] = Story.live and Desk.baseWaiting[d] = mine[d] }

pred siteSame    { live' = live and waiting' = waiting and aud' = aud }
pred readersSame { Read' = Read and GotFile' = GotFile }
pred deskSame    { screen' = screen and baseLive' = baseLive and baseWaiting' = baseWaiting and saved' = saved }
pred bookSame    { Typed' = Typed and Pressed' = Pressed and Dropped' = Dropped }

-- After this device talks to the site, it knows what is there.
pred synced[d: Device] {
  all e: Device - d | Desk.screen'[e] = Desk.screen[e] and Desk.baseLive'[e] = Desk.baseLive[e]
    and Desk.baseWaiting'[e] = Desk.baseWaiting[e] and (e in Desk.saved' iff e in Desk.saved)
  Desk.baseLive'[d] = Story.live'
  Desk.baseWaiting'[d] = Story.waiting'[d]
  Desk.screen'[d] = (some Story.waiting'[d] implies Story.waiting'[d] else Story.live')
  d in Desk.saved'
}
-- Write the waiting version this device sees (everyone's, or only its own).
pred setWaiting[d: Device, v: lone Version] {
  some OwnCopies
    implies Story.waiting' = Story.waiting - d -> Version + d -> v
    else Story.waiting' = Device -> v
}

pred init {
  Story.aud = Nobody
  no Story.waiting
  Desk.screen = Device -> Story.live
  Desk.baseLive = Device -> Story.live
  no Desk.baseWaiting
  Desk.saved = Device
  Typed = Story.live
  no Pressed and no Dropped and no Read and no GotFile
}

------------------------------------------------------------------- what happens

-- The author types something new on one device.
pred type_[d: Device, v: Version] {
  v not in Typed
  Typed' = Typed + v and Pressed' = Pressed and Dropped' = Dropped
  Desk.screen' = Desk.screen ++ d -> v
  Desk.saved' = Desk.saved - d
  baseLive' = baseLive and baseWaiting' = baseWaiting
  siteSame and readersSame
}

-- It saves itself. Refused (nothing happens) when the story has moved on.
pred save[d: Device] {
  d not in Desk.saved and upToDate[d]
  posted implies (setWaiting[d, Desk.screen[d]] and live' = live)
         else    (Story.live' = Desk.screen[d] and waiting' = waiting)
  aud' = aud and synced[d] and bookSame and readersSame
}

-- Refused, the author looks at the other version and takes it instead.
pred takeTheirs[d: Device] {
  not upToDate[d]
  Dropped' = Dropped + (Desk.screen[d] - newest[d]) and Typed' = Typed and Pressed' = Pressed
  siteSame and synced[d] and readersSame
}

-- Post or Update: what is on screen goes to whoever the stamp says.
pred press[d: Device, a: Members + Everyone] {
  upToDate[d]
  Story.live' = Desk.screen[d]
  setWaiting[d, none]
  Story.aud' = a
  Pressed' = Pressed + Desk.screen[d] and Typed' = Typed and Dropped' = Dropped
  synced[d] and readersSame
}

-- Only the stamp changes, on a story that is out. (RULE 1)
pred stamp[d: Device, a: Members + Everyone] {
  posted and upToDate[d] and d in Desk.saved and a != Story.aud
  Story.aud' = a
  some StampCarries implies (Story.live' = newest[d] and setWaiting[d, none])
                    else    (live' = live and waiting' = waiting)
  synced[d] and bookSame and readersSame
}

-- Off the site, back to a draft. (RULE 2)
pred takeBack[d: Device] {
  posted and upToDate[d] and d in Desk.saved
  Story.aud' = Nobody
  some TakeBackOld implies live' = live else Story.live' = newest[d]
  setWaiting[d, none]
  synced[d] and bookSame and readersSame
}

-- "Put it back": the author lets the waiting version go.
pred putBack[d: Device] {
  some mine[d] and upToDate[d]
  Dropped' = Dropped + mine[d] + Desk.screen[d] - Story.live and Typed' = Typed and Pressed' = Pressed
  setWaiting[d, none]
  live' = live and aud' = aud and synced[d] and readersSame
}

-- Somebody reads the story, and with it its files. The server serves `live`
-- and nothing else, and a file only if `live` uses it.
pred read_ {
  posted
  Read' = Read + Story.live
  GotFile' = GotFile + Story.live.files
  siteSame and deskSame and bookSame
}

pred stutter { siteSame and readersSame and deskSame and bookSame }

fact traces {
  init
  always (
    stutter or read_
    or (some d: Device, v: Version | type_[d, v])
    or (some d: Device | save[d] or takeTheirs[d] or takeBack[d] or putBack[d])
    or (some d: Device, a: Members + Everyone | press[d, a] or stamp[d, a])
  )
}

pred asProposed { no StampCarries and no TakeBackOld and no OwnCopies }

--------------------------------------------------------------------- properties

-- Half a sentence never goes live: readers only get what was on screen when
-- Post or Update was pressed.
pred onlyPressed { always Read in Pressed }

-- A picture that was only ever in waiting changes never reaches a reader.
pred waitingFilesStayPrivate { always GotFile in Pressed.files }

-- There is never more than one version waiting, whichever device you ask.
pred oneWaiting { always lone Story.waiting[Device] }

-- A draft has nothing waiting: it is the draft.
pred draftsHaveNoWaiting { always (not posted implies no Story.waiting) }

assert OnlyPressed             { asProposed implies onlyPressed }
assert WaitingFilesStayPrivate { asProposed implies waitingFilesStayPrivate }
assert OneWaiting              { asProposed implies oneWaiting }
assert DraftsHaveNoWaiting     { asProposed implies draftsHaveNoWaiting }

-- Taking a story back never costs the author saved words.
-- (`all v: newest[d]` and not `let`: a let is read again after the step.)
assert TakeBackKeepsWords {
  asProposed implies always all d: Device | takeBack[d] implies (all v: newest[d] | after Story.live = v)
}
-- Update on one device never goes over changes saved on the other unseen.
assert UpdateSawEverything {
  asProposed implies always all d: Device, a: Audience | press[d, a] implies Story.waiting[Device] in Desk.baseWaiting[d]
}

check OnlyPressed             for 4 but 9 steps
check WaitingFilesStayPrivate for 3 but 8 steps
check OneWaiting              for 4 but 9 steps
check DraftsHaveNoWaiting     for 4 but 9 steps
check TakeBackKeepsWords      for 4 but 9 steps
check UpdateSawEverything     for 4 but 9 steps

-- EXPECTED TO FAIL: what each of the other rules costs.
assert StampCarriesIsSafe { (some StampCarries and no TakeBackOld and no OwnCopies) implies onlyPressed }
assert TakeBackOldIsSafe {
  (no StampCarries and some TakeBackOld and no OwnCopies)
    implies always all d: Device | takeBack[d] implies (all v: newest[d] | after Story.live = v)
}
assert OwnCopiesIsSafe {
  (no StampCarries and no TakeBackOld and some OwnCopies)
    implies always all d: Device, a: Audience | press[d, a] implies Story.waiting[Device] in Desk.baseWaiting[d]
}
check StampCarriesIsSafe for 4 but 9 steps   -- expect a counterexample
check TakeBackOldIsSafe  for 4 but 9 steps   -- expect a counterexample
check OwnCopiesIsSafe    for 4 but 9 steps   -- expect a counterexample

-- Sanity: start a change on the laptop, finish it on the phone, and send it.
run startHereFinishThere {
  asProposed
  some v, w: Version {
    eventually (posted and type_[Laptop, v] and after eventually (save[Laptop] and after eventually (
      takeTheirs[Phone] and after eventually (type_[Phone, w] and after eventually (
        press[Phone, Everyone] and after eventually w in Read)))))
  }
} for 4 but 12 steps

-- Sanity: a story is taken back, and its stamp changed, while words wait. If
-- these could not happen, the checks above would hold for no reason.
run takenBackWhileWaiting {
  asProposed
  eventually (some d: Device | some mine[d] and takeBack[d])
} for 4 but 9 steps
run stampedWhileWaiting {
  asProposed
  eventually (some d: Device, a: Members + Everyone | some mine[d] and stamp[d, a])
} for 4 but 9 steps
run refusedSave {
  asProposed
  eventually (some d: Device | d not in Desk.saved and not upToDate[d] and takeTheirs[d])
} for 4 but 9 steps
