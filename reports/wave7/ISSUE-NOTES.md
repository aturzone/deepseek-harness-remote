# Wave 7: notes for GitHub issues

Applied 2027-01-01 by the lead: #184–#186 fixed on `main` (`65c3dd0`) and closed; #22 updated with P-5 product runs (unpatched/patched 60/120) and the late-frame finding; `team/blood-patches` kept unmerged; upstream comment still a draft.

| Issue | Update | State |
| --- | --- | --- |
| #22 Engine, D-33 | The staged patches are built on `team/blood-patches` (D-136), with guard, full check and builds. Probe APKs with and without them are ready for P-5. The late frames are explained: in S-6c way d, 81 of 84 started late because the frame before was still in `vkQueuePresentKHR`; without that `over%` is 0.70. Gate and formula unchanged. **First P-5 runs of the product (not by this wave's agent, provisional):** 60 Hz 46–55% without and 21–27% with the patches, so the patches help and are not enough | Open, `priority/p0`. Next: patched at 120 Hz, and a run with a saved log to split own work from late starts |
| #184 Blank message | Fixed on `fix/small`: no-break and other Unicode spaces, joiners and direction marks alone are a blank. Also for a note to another agent and the reason of a refusal | Close when `fix/small` is on `main` |
| #185 Persian digits | Fixed on `fix/small`: Persian and Arabic digits and `٫` in number fields; the source gets Latin digits. A separator between thousands stays refused | As above |
| #186 Blank required answer | Fixed on `fix/small`, also for own words beside a choice. Optional fields are unchanged | As above |
| #174 S-3 | S-3w is rebuilt with the probe of #183 (`spikes/S-3w/README.md`) | Open, needs the phone |
| #183 Probe lines | In both new probe APKs and in S-3w | No change |

## Upstream: anomalyco/blood#14387

`late-frames/upstream-comment.md` is a draft that answers question 3 of the issue. **Not posted.** It is safe to post before the product runs; it speaks only of S-6c. It names no person and no path. D-137 covers one issue and its corrections, not further comments, so posting needs a word from the owner or the lead.

## Possible new issue

**Time fields of an automation take only Latin digits** (`type/bug` `area/core` `priority/p3`). "Every ۵ minutes" is a free text that the DSH adapter reads itself (`seconds` in `core/adapter/dsh/forms.blood`). It is no number field, so #185 does not cover it. Read in the code, not tried against a server.
