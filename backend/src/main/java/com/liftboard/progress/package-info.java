/**
 * Progress: levels, XP and achievements with badges (docs/PLAN.md section 18, docs/adr/0021).
 * XP is a ledger written by outbox handlers, and achievements are decided on the server from a
 * snapshot of the lifter's lifts, social counts and gym records. Nothing else depends on this package.
 */
package com.liftboard.progress;
