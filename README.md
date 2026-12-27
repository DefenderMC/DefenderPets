# DefenderPets 🐕

**More life for tame dogs in survival Minecraft. New breeds, puppies, beds, a ball, tricks and a whistle. No mods for players.**

![Labrador, husky and dachshund, and their puppies](docs/dogs.png)

<sub>Pictures are drawn from the plugin's own models, not taken in the game.</sub>

**New here?** [Install it](#install), then follow [the guide](#the-guide).

## What it can do

- **Three real breeds**: labrador, husky and dachshund have their own body, and so do their puppies
- **They live**: they greet you, beg for meat, dig, roll over, bark at monsters, run around and take a nap
- **Things for your dog**: beds in 16 colours, a house with its name, a bowl and a ball that it brings back
- **Tricks**: spin, jump, paw and roll
- **They come along**: on the train of [DefenderTrain](https://github.com/DefenderMC/DefenderTrain) and in the lift of [DefenderLift](https://github.com/DefenderMC/DefenderLift)
- **Fair**: they stay the normal wolves of the game. No extra health, no extra damage

## Install

1. Install [PacketEvents](https://modrinth.com/plugin/packetevents). The plugin also starts without it, but then all dogs look like wolves.
2. Download the jar from [Releases](https://github.com/DefenderMC/DefenderPets/releases) and put it into the `plugins` folder of your Paper server.
3. Set [DefenderPack](https://github.com/DefenderMC/DefenderPack) 2.0.0 or newer as the server's resource pack. [Here is how](https://github.com/DefenderMC/DefenderPack#how-to-install-it).
4. **Restart the server.** A reload is not enough, because the game reads the new fur only at the start.

## The guide

1. [Get your dog](#1-get-your-dog)
2. [Every day](#2-every-day)
3. [A place to sleep](#3-a-place-to-sleep)
4. [Food](#4-food)
5. [Play](#5-play)
6. [Tricks](#6-tricks)
7. [Call your dogs](#7-call-your-dogs)
8. [It does not work?](#it-does-not-work)

Everything can be crafted in survival. **Punch** a bed, a bowl or a house to take it back. Only the owner and admins can do that.

### 1. Get your dog

1. Tame a wolf with bones, like in the normal game.
2. Right-click it with the **Dog Brush** until it has the fur you like: husky, labrador, dachshund, shepherd or black. Shift + right-click gives it its old fur back.
3. Give it a name with a name tag. The name is over its head.

<img src="docs/recipes/brush.png" width="400" alt="Recipe: Dog Brush">

Some wild wolves have the new fur already. Shepherd and black still look like wolves.

**Puppies:** feed two grown dogs meat, like in the normal game. Two of one breed get a puppy of that breed. Two different ones get a puppy of one of the two.

### 2. Every day

| What | How |
|---|---|
| Sit and stand up | Right-click it with an empty hand, or `/dog sit` |
| Pet it | Shift + right-click with an empty hand |
| Take it on the train or in the lift | Up to 3 dogs that follow you come along by themselves |

### 3. A place to sleep

![Dogs in their beds](docs/beds.png)

**Dog Bed.** Right-click it, and your nearest dog lies down there. Right-click it again, and it gets up. At night your dog goes there by itself. The colour of the wool is the colour of the bed.

**Dog House.** It works like a bed and has the dog's name over the door. Shift + right-click it to choose whose house it is.

<img src="docs/recipes/bed.png" width="400" alt="Recipe: Dog Bed"> <img src="docs/recipes/house.png" width="400" alt="Recipe: Dog House">

A dog that you sent to bed stays there, also when you go away. Click its bed again to wake it.

### 4. Food

<img src="docs/recipes/bowl.png" width="400" alt="Recipe: Dog Bowl">

Right-click the **Dog Bowl** with meat. It holds 16 pieces. A hurt dog walks there and eats by itself.

### 5. Play

<img src="docs/recipes/ball.png" width="400" alt="Recipe: Dog Ball">

Right-click to throw the **Dog Ball**, or Shift + right-click for a soft throw. Your nearest dog brings it back. Puppies are too small for that.

### 6. Tricks

<img src="docs/recipes/treat.png" width="400" alt="Recipe: Dog Treat. Gives 8">

1. Right-click your dog with a **Dog Treat**. After 3 treats it knows the trick.
2. Shift + right-click chooses another trick.
3. Then type `/dog spin`, `/dog jump`, `/dog paw` or `/dog roll`. Only the three real breeds can roll.

### 7. Call your dogs

<img src="docs/recipes/whistle.png" width="400" alt="Recipe: Dog Whistle">

Right-click the **Dog Whistle**, and your dogs come, also from far away. Shift + right-click calls the sitting and sleeping ones too. It only works inside one world, so not from the Nether.

### It does not work?

| Problem | Answer |
|---|---|
| The dog looks like a normal wolf | Brush it. Also check that the resource pack is on and that the server has PacketEvents |
| The items look like echo shards | The resource pack is missing |
| The dog does not follow me | It sits, or it was sent to bed. Right-click it, or call it with Shift and the whistle |
| It does not learn | Puppies can't learn tricks yet |

## Commands

| Command | What it does | Permission |
|---|---|---|
| `/dog sit` | Your nearest dog sits or stands up | everyone |
| `/dog <spin\|jump\|paw\|roll>` | A trick that it has learned | everyone |
| `/pets give everything` or `/pets give bed blue 2` | Gives the items | `defenderpets.admin` |
| `/pets fur <husky\|golden\|dachshund\|shepherd\|black\|old>` | New fur for your nearest dog. Golden is the labrador | `defenderpets.admin` |
| `/pets change <name> <fur>` | New fur for a dog by its name, also from the console | `defenderpets.admin` |
| `/pets teach` | Your nearest dog knows all tricks at once | `defenderpets.admin` |
| `/pets bedtime` | The dogs go to bed now | `defenderpets.admin` |
| `/pets stats` | What the dogs cost the server | `defenderpets.admin` |
| `/pets reload` | Reads `config.yml` again | `defenderpets.admin` |

OPs have the permission. `config.yml` explains every setting, for example how big the dogs are and where wild wolves have the new fur.

## Build it yourself

You need Java 21 or newer and Maven.

```
mvn package
```

The jar is then `target/DefenderPets-2.0.1.jar`.

## Good to know

- The new fur is a small data pack that the plugin writes into its own folder.
- **Before you take the plugin away**, give the dogs their old fur back with the brush, and pick up beds, bowls and houses. We have not tried what happens otherwise.
- The three breeds sleep with closed eyes. The normal wolves of the game keep them open, because we don't put changed pictures of the game into our pack.
- The inner name `stalin:` is from the first version. Items that players already own depend on it, so it stays.

## About

Made by Defender_XD1 for our own SMP, with a lot of help from AI. Tested on Paper 26.3.

## Licence

[GPL-3.0](LICENSE). It uses the API of PacketEvents (GPL-3.0).
