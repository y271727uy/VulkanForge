# Frame context

RenderEvent.context provides read-only data associated with one supported
stage callback:

- frame() contains an adapter-owned monotonically increasing identifier,
  partialTick, window size, and optional camera/world/player snapshots.
- stage() and passType() identify the logical API boundary and broad category.
- target() is descriptive renderer-owned target metadata.
- capabilities() reports which pieces of this snapshot are available.

The frame number is not a Vulkan submission index, swapchain image index, or
GPU synchronization token. Level and GUI callbacks belonging to the same
adapter frame may share a number. GUI-only activity can establish the first
number for a frame. Addons must not infer ordering or GPU lifetime from it.

Callbacks are delivered synchronously on the thread that dispatches the
underlying Forge client event. The current integration does not create an
asynchronous callback worker. Addons should keep callbacks short and must not
block or mutate renderer-owned state.

CameraInfo position is in Minecraft world coordinates. The rotation values
follow the degrees-valued camera rotations supplied by the current Forge
camera. The quaternion, pose/view matrix, and projection matrix are defensive
copies. Camera data is absent at the GUI stages because those hooks do not
provide a level camera.

WorldInfo and EntityInfo are metadata snapshots. The current adapter supplies
the client dimension, game time, and player metadata; it does not enumerate
the world or expose live entities.

API-produced frame, camera, world, entity, target, and capability objects are
data snapshots for the callback. They do not represent live GPU resources and
must not be used as renderer handles after the addon lifecycle ends.
