# Entity collision geometry

## Current alpha

Dropz uses the world-space Minecraft bounding box of each nearby living entity, boat, or minecart. Rayon takes a game-thread snapshot, reuses a kinematic Bullet box for each nearby entity, and interpolates its motion over the physics substeps. Side contacts transfer momentum from the measured bounds change over each Minecraft tick. Stationary top contacts use friction. Moving tops transfer tangential momentum through bounded traction based on the measured contact velocity. Minecraft continues to own entity movement. Queries are shared by nearby drops in the same spatial cell. Sleeping drops participate in the lookup so a moving proxy can wake them.

The proxy is a single box. It can support an item above a sheep's back but it cannot distinguish its lowered head or its legs. The same approximation covers boats of different models and minecarts carrying different cargo. A large change in position recreates the proxy at the destination, which avoids sweeping it along a teleport path.

## Recommended next step

Prototype a small server-side compound proxy per supported entity type. Begin with a body and separate head for one mob, followed by a floor and side rails for one boat. Author offsets, extents, and limited pose rules in server data or code. Base pose rules on values the server already owns, such as a head's pitch, a mob's pose or a vehicle's orientation. Sync the chosen proxy type and needed animation state alongside normal entity state. General models can keep the existing box until they have an authored proxy.

Minecraft's baked client model stores hierarchies of cubes. Child transforms are composed during rendering and can include partial ticks, animation logic, model substitutions, or resource-pack changes that the dedicated server cannot see. Rayon's ground-item capture is useful for inspecting dimensions, but its client-side vertex upload is a poor source of server-authoritative animated colliders. A server-authored proxy makes collision semantics consistent across players and resource packs and lets mod authors opt in explicitly.

Keep the proxy budget small and interpolate existing child transforms or kinematic primitives only for entities next to drops. Replacing a triangle mesh each animation tick would add allocation, broadphase work, and more expensive contacts. Begin with a fixed primitive count per entity and benchmark contact cost, sleeping behavior, and memory before adding legs or more animation.

## Player-walkable drops

Player support would require the voxel movement resolver and player prediction to agree with the current pose and velocity of a moving Bullet body. A full reciprocal solver on small items could cause unstable stacking, step-up jitter, or disagreement with server collision and movement checks. A future experiment can restrict support to an opt-in set of large, stable, load-bearing bodies. Evaluate player step height, support loss, moving platforms and client/server reconciliation before considering ordinary drops. Alpha interactions remain one-way.

References

- [Minecraft 1.21.1 EntityModelSet](https://lexxie.dev/neoforge/1.21.1/net/minecraft/client/model/geom/EntityModelSet.html)
- [Minecraft 1.21.1 PartDefinition](https://aldak.netlify.app/javadoc/1.21.1-21.1.x/net/minecraft/client/model/geom/builders/partdefinition)
- [Libbulletjme rigid bodies](https://stephengold.github.io/Libbulletjme/lbj-en/English/rigidbody.html)
