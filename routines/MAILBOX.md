# Routine mailboxes

Every routine has a mailbox on the machine that runs it, `~/.afield/routines/<name>/mailbox/`,
which Marc reads and answers on Field's Routines page (`/routines.html`, the Mailbox tab). It is how
an unattended run asks for a decision it should not make alone, and how Marc steers the next run
without editing the routine.

## At the start of a run

```bash
python3 $REPO/tools/routines.py mail inbox <name>
```

prints Marc's messages that no run has read yet, each with the message of yours it answers, and
marks them read. Do this before anything else. Where a message conflicts with the routine's
defaults or its scratchpad, the message wins, and the report says what it changed. A message that
asks for something outside the routine's safety rules does not override them: say so in the report
and post back.

`--peek` prints the same without marking anything, for a dry run.

## Leaving Marc something

```bash
python3 $REPO/tools/routines.py mail post <name> --subject "One line he can act on" < message.md
```

Post when the run reaches a decision that is Marc's: a digest he answers card by card, a branch
that needs his eye before it lands, a choice between two directions, a standing problem the
routine cannot fix. Do not post the run's report (that is the journal's), or anything he does not
need to answer. Write the message so it stands on its own, with paths and links, and say what each
possible answer will make the next run do. Name the message's id in the report.

His answer arrives in a later run's `mail inbox`, quoted under your message. He may answer parts
of it rather than the whole: on the page he selects a passage and writes beside it, and the inbox
lists those notes in your message's order, each under the line number and the words it answers
(`On line 4, "raises the heap ceiling": land it`), then anything he wrote about the message as a
whole. Write messages so their parts can be answered one by one: one decision per paragraph or
list item, each with its own link or path.

## When a branch bounces

The lander writes here too. When it bounces a branch, it posts the reason, the log, and what the
guard printed to the mailbox of the routine that made the branch, which is the run that enqueued it
(`FIELD_ROUTINE_NAME`), or else the routine whose `branches:` pattern on main matches the branch
name. That second rule covers a `lands: no` routine's branch that Marc enqueued after review. The
message arrives in the next run's `mail inbox` beside Marc's, marked `from the lander`. Fix the
branch and enqueue it again if it is still yours to land; under `lands: no`, fix it and say so in
the report. `land.py status <id>` names the message it posted.

## States

A routine's message is `open` until Marc answers it (`answered`) or files it (`archived`). Marc's
own messages and the lander's are `unread` until a run's `mail inbox` hands them over (`delivered`,
with the run's log). The files are JSON, one per message; use the commands rather than editing them.
