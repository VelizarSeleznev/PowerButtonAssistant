import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm';
import './style.css';

const canvas = document.querySelector('#avatar');
const statusNode = document.querySelector('#status');
const renderer = new THREE.WebGLRenderer({
  canvas,
  alpha: true,
  antialias: true,
  powerPreference: 'high-performance',
});

renderer.setClearColor(0x000000, 0);
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.outputColorSpace = THREE.SRGBColorSpace;

const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(28, 1, 0.1, 20);
camera.position.set(0, 1.25, 4.0);

const keyLight = new THREE.DirectionalLight(0xffffff, 2.2);
keyLight.position.set(1.8, 2.8, 3.0);
scene.add(keyLight);
scene.add(new THREE.AmbientLight(0xffffff, 1.0));

const clock = new THREE.Clock();
const state = {
  current: 'idle',
  mouthLevel: 0,
  speaking: false,
  vrm: null,
  modelRoot: null,
  mixer: null,
  loadToken: 0,
  config: {
    scale: 1.16,
    offsetX: 0,
    offsetY: -0.86,
    rotationY: 0,
    modelPath: 'models/vipe_hero_2720.vrm',
    modelName: 'VIPE Hero',
  },
  blink: 0,
  nextBlinkAt: 1.2,
  loadError: null,
};

const expressionAliases = {
  blink: ['blink'],
  happy: ['happy', 'joy'],
  aa: ['aa', 'a'],
  ee: ['ee', 'e'],
  ih: ['ih', 'i'],
  oh: ['oh', 'o'],
  ou: ['ou', 'u'],
};

function resize() {
  const width = Math.max(window.innerWidth, 1);
  const height = Math.max(window.innerHeight, 1);
  renderer.setSize(width, height, false);
  camera.aspect = width / height;
  camera.updateProjectionMatrix();
}

window.addEventListener('resize', resize);
resize();

function setExpression(name, value) {
  if (!state.vrm?.expressionManager) return;
  const aliases = expressionAliases[name] || [name];
  for (const alias of aliases) {
    try {
      if (state.vrm.expressionManager.getExpressionTrackName(alias) != null) {
        state.vrm.expressionManager.setValue(alias, value);
        return;
      }
    } catch {
      try {
        state.vrm.expressionManager.setValue(alias, value);
        return;
      } catch {
        // Keep trying aliases.
      }
    }
  }
}

function clearMouth() {
  for (const key of ['aa', 'ee', 'ih', 'oh', 'ou']) {
    setExpression(key, 0);
  }
}

function setMouthShape(level, elapsed) {
  const amount = THREE.MathUtils.clamp(level, 0, 1);
  clearMouth();
  if (amount <= 0.01) return;

  const shapes = ['aa', 'ee', 'ih', 'oh', 'ou'];
  const index = Math.floor(elapsed * 8) % shapes.length;
  setExpression(shapes[index], amount);
}

function setState(nextState) {
  const allowed = new Set(['idle', 'listening', 'thinking', 'speaking', 'error']);
  state.current = allowed.has(nextState) ? nextState : 'idle';
  document.documentElement.dataset.state = state.current;
  statusNode.textContent = state.current;
}

function sayStarted() {
  state.speaking = true;
  setState('speaking');
}

function sayEnded() {
  state.speaking = false;
  state.mouthLevel = 0;
  clearMouth();
  setState('idle');
}

function setConfig(nextConfig) {
  const parsed = typeof nextConfig === 'string' ? JSON.parse(nextConfig) : nextConfig;
  if (!parsed || typeof parsed !== 'object') return;
  const previousModelPath = state.config.modelPath;
  state.config = {
    scale: Number.isFinite(parsed.scale) ? parsed.scale : state.config.scale,
    offsetX: Number.isFinite(parsed.offsetX) ? parsed.offsetX : state.config.offsetX,
    offsetY: Number.isFinite(parsed.offsetY) ? parsed.offsetY : state.config.offsetY,
    rotationY: Number.isFinite(parsed.rotationY) ? parsed.rotationY : state.config.rotationY,
    modelPath: typeof parsed.modelPath === 'string' && parsed.modelPath ? parsed.modelPath : state.config.modelPath,
    modelName: typeof parsed.modelName === 'string' && parsed.modelName ? parsed.modelName : state.config.modelName,
  };
  if (state.config.modelPath !== previousModelPath) {
    loadAvatar(state.config.modelPath).catch(handleLoadError);
  }
  applyAvatarTransform(clock.elapsedTime);
}

function applyAvatarTransform(elapsed = 0) {
  if (!state.modelRoot) return;
  const bob = Math.sin(elapsed * 1.4) * 0.018;
  const sway = Math.sin(elapsed * 0.8) * 0.035;
  state.modelRoot.scale.setScalar(state.config.scale);
  state.modelRoot.position.x = state.config.offsetX;
  state.modelRoot.position.y = state.config.offsetY + bob;
  state.modelRoot.position.z = 0;
  state.modelRoot.rotation.x = Math.sin(elapsed * 0.7) * 0.018;
  state.modelRoot.rotation.y = state.config.rotationY;
  state.modelRoot.rotation.z = sway * 0.08;
}

window.Avatar = {
  setState,
  setMouth(level) {
    state.mouthLevel = Number.isFinite(level) ? level : 0;
  },
  setConfig,
  setModel(modelPath) {
    if (typeof modelPath !== 'string' || !modelPath) return;
    state.config.modelPath = modelPath;
    loadAvatar(modelPath).catch(handleLoadError);
  },
  sayStarted,
  sayEnded,
};

function disposeObject(root) {
  if (!root) return;
  root.traverse((object) => {
    if (object.geometry) object.geometry.dispose?.();
    const materials = Array.isArray(object.material) ? object.material : [object.material];
    for (const material of materials) {
      if (!material) continue;
      for (const key of Object.keys(material)) {
        const value = material[key];
        if (value?.isTexture) value.dispose?.();
      }
      material.dispose?.();
    }
  });
}

function clearCurrentModel() {
  if (state.modelRoot) {
    scene.remove(state.modelRoot);
    disposeObject(state.modelRoot);
  }
  state.vrm = null;
  state.modelRoot = null;
  state.mixer = null;
  clearMouth();
}

async function loadAvatar(modelPath = state.config.modelPath) {
  const loadToken = ++state.loadToken;
  setState('thinking');
  const loader = new GLTFLoader();
  loader.register((parser) => new VRMLoaderPlugin(parser));
  const gltf = await loader.loadAsync(modelPath);
  if (loadToken !== state.loadToken) return;
  const vrm = gltf.userData.vrm;

  clearCurrentModel();

  if (vrm) {
    VRMUtils.rotateVRM0(vrm);
    VRMUtils.removeUnnecessaryVertices(gltf.scene);
    VRMUtils.combineSkeletons(gltf.scene);
    state.vrm = vrm;
    state.modelRoot = vrm.scene;
    scene.add(vrm.scene);
    applyRelaxedPose(vrm);
  } else {
    state.modelRoot = gltf.scene;
    scene.add(gltf.scene);
  }

  if (gltf.animations?.length) {
    state.mixer = new THREE.AnimationMixer(state.modelRoot);
    const action = state.mixer.clipAction(gltf.animations[0]);
    action.reset().play();
  }

  applyAvatarTransform();
  setState('idle');
  window.AvatarAndroid?.onRendererReady?.();
}

function handleLoadError(error) {
  state.loadError = error;
  console.error(error);
  setState('error');
  statusNode.textContent = 'error';
  window.AvatarAndroid?.onRendererError?.(String(error?.message || error || 'Avatar load failed'));
}

function applyRelaxedPose(vrm) {
  const boneRotation = (boneName, x, y, z) => {
    const node = vrm.humanoid?.getNormalizedBoneNode?.(boneName);
    if (!node) return;
    node.rotation.set(x, y, z);
  };

  boneRotation('leftUpperArm', 0.12, 0.0, 1.12);
  boneRotation('rightUpperArm', 0.12, 0.0, -1.12);
  boneRotation('leftLowerArm', 0.0, 0.0, 0.18);
  boneRotation('rightLowerArm', 0.0, 0.0, -0.18);
  boneRotation('leftHand', 0.0, 0.0, 0.1);
  boneRotation('rightHand', 0.0, 0.0, -0.1);
  vrm.humanoid?.update?.();
}

function updateBlink(delta, elapsed) {
  state.nextBlinkAt -= delta;
  if (state.nextBlinkAt <= 0) {
    state.blink = 1;
    state.nextBlinkAt = 2.5 + Math.random() * 3.0;
  }
  state.blink = Math.max(0, state.blink - delta * 8);
  setExpression('blink', state.blink);

  if (state.current === 'listening') {
    setExpression('happy', 0.18 + Math.sin(elapsed * 3) * 0.04);
  } else {
    setExpression('happy', 0.06);
  }
}

function animate() {
  requestAnimationFrame(animate);
  const delta = clock.getDelta();
  const elapsed = clock.elapsedTime;

  if (state.vrm) {
    applyAvatarTransform(elapsed);
    updateBlink(delta, elapsed);

    const automaticMouth = state.speaking ? 0.24 + Math.abs(Math.sin(elapsed * 10.5)) * 0.58 : 0;
    setMouthShape(Math.max(state.mouthLevel, automaticMouth), elapsed);
    state.vrm.update(delta);
  }
  if (state.mixer) {
    state.mixer.update(delta);
  }

  renderer.render(scene, camera);
}

loadAvatar().catch(handleLoadError);

animate();
