# Input polling

Each view owns an `InputSnapshot`. An `InputBindings` profile maps physical controls
to logical actions on the input thread. Register actions before applying saved settings.

```java
InputBindings bindings = new InputBindings();
Action moveRight = new Action("player.moveRight");
Input move = bindings.bind(moveRight,
    BindingDefinition.of("move.keyboard", "<Keyboard>/d"),
    BindingDefinition.of("move.gamepad", "<Gamepad>/leftStick/right"));
```

## Sampling and consumption

Poll devices, then call `bindings.update(snapshot, deltaSeconds)` with the elapsed
time since the last poll. The returned binding is live. Its held state reflects
the latest update, even when several polls precede a logic tick.

| Query | Meaning |
| --- | --- |
| `pressed()` | A press occurred since the last clear. |
| `released()` | A release occurred since the last clear. |
| `isDown()` | The control was held at the latest update. |
| `repeated()` | A held control generated a repeat. |
| `pressedOrRepeated()` | A press or repeat occurred. |

A quick tap can leave both `pressed()` and `released()` true while `isDown()` is
false. Use `pressed()` alone for a click. Use `isDown()` for continuous movement.
The flags do not count multiple taps or record their order.

Queries do not consume input. A view created with `snapshot.makeView()` shares
device state. Calling `markAccepted(input)` affects that view and its descendants.
After all consumers finish, call `bindings.clearFrameState()` and
`snapshot.clearFrameState()` to clear transient flags and deltas.

Raw device queries such as `snapshot.keyboard().isPressed(key)` read the physical
state directly. They can change when the backend delivers new input.

## Binding profiles

Each definition describes one alternative. Its first control supplies the value
and the remaining controls form a chord. Analog controls use separate press and
release thresholds. Wheel bindings expose movement through `deltaX()` and `deltaY()`.

`InputBindings.CODEC` stores binding definitions. Apply a saved profile with
`bindings.rebind(settings)`. Unknown actions are ignored and missing actions keep
their defaults. Existing references to bound inputs remain valid.
