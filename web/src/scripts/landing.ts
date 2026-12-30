/**
 * Landing page motion: pinned story, scroll parallax, reveals, pointer tilt and
 * the reading progress line. Decorative motion is skipped when the visitor
 * prefers reduced motion; the story still changes content.
 */

const root = document.documentElement;
const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)");

type ParallaxItem = {
  element: HTMLElement;
  speed: number;
  rotate: number;
  max: number;
  center: number;
};

const setup = () => {
  /* ---------- mobile menu ---------- */

  const menuButton = document.querySelector<HTMLButtonElement>(
    "[data-menu-button]"
  );
  const mobileMenu = document.querySelector<HTMLElement>("[data-mobile-menu]");

  if (menuButton && mobileMenu) {
    const setOpen = (open: boolean) => {
      menuButton.setAttribute("aria-expanded", String(open));
      menuButton.setAttribute("aria-label", open ? "Close menu" : "Open menu");
      mobileMenu.hidden = !open;
    };

    menuButton.addEventListener("click", () => {
      setOpen(menuButton.getAttribute("aria-expanded") !== "true");
    });

    mobileMenu.querySelectorAll("a").forEach((link) => {
      link.addEventListener("click", () => setOpen(false));
    });

    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape") setOpen(false);
    });

    window
      .matchMedia("(min-width: 721px)")
      .addEventListener("change", (event) => {
        if (event.matches) setOpen(false);
      });
  }

  /* ---------- copy command ---------- */

  const copyButton = document.querySelector<HTMLButtonElement>(
    "[data-copy-command]"
  );

  if (copyButton) {
    const command =
      copyButton
        .closest("[data-command]")
        ?.querySelector("code")
        ?.textContent?.trim() ?? "";
    let copyTimer = 0;

    const copyText = async (text: string) => {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
        return;
      }

      const field = document.createElement("textarea");
      field.value = text;
      field.setAttribute("readonly", "");
      field.style.position = "fixed";
      field.style.opacity = "0";
      document.body.append(field);
      field.select();
      document.execCommand("copy");
      field.remove();
    };

    copyButton.addEventListener("click", async () => {
      try {
        await copyText(command);
      } catch {
        return;
      }

      copyButton.textContent = "Copied";
      copyButton.setAttribute("data-copied", "");
      window.clearTimeout(copyTimer);
      copyTimer = window.setTimeout(() => {
        copyButton.textContent = "Copy";
        copyButton.removeAttribute("data-copied");
      }, 1800);
    });
  }

  /* ---------- pinned story ---------- */

  const story = document.querySelector<HTMLElement>("[data-story]");

  if (story) {
    const storySteps = Array.from(
      story.querySelectorAll<HTMLElement>("[data-story-step]")
    );
    const storyPanes = Array.from(
      story.querySelectorAll<HTMLElement>("[data-story-pane]")
    );
    const storyMeter = Array.from(
      story.querySelectorAll<HTMLElement>(".lp-story__meter span")
    );
    const storyWords = Array.from(
      story.querySelectorAll<HTMLElement>("[data-story-word]")
    );

    let activeStory = -1;
    let storyFrame = 0;

    const updateStory = () => {
      storyFrame = 0;
      const rect = story.getBoundingClientRect();
      const scrollable = story.offsetHeight - window.innerHeight;
      const progress =
        scrollable > 0 ? Math.min(1, Math.max(0, -rect.top / scrollable)) : 0;
      const index = Math.min(
        storySteps.length - 1,
        Math.floor(progress * storySteps.length)
      );

      story.style.setProperty("--story-progress", progress.toFixed(4));

      if (index === activeStory) return;
      activeStory = index;
      story.dataset.active = String(index);
      storySteps.forEach((step, i) => {
        step.classList.toggle("is-active", i === index);
      });
      storyPanes.forEach((pane) => {
        pane.classList.toggle(
          "is-active",
          Number(pane.dataset.storyPane) === index
        );
      });
      storyMeter.forEach((segment, i) => {
        segment.classList.toggle("is-done", i <= index);
      });
      storyWords.forEach((word) => {
        word.classList.toggle(
          "is-active",
          Number(word.dataset.storyWord) === index
        );
      });
    };

    const requestStory = () => {
      if (storyFrame !== 0) return;
      storyFrame = window.requestAnimationFrame(updateStory);
    };

    updateStory();
    window.addEventListener("scroll", requestStory, { passive: true });
    window.addEventListener("resize", requestStory, { passive: true });
  }

  if (reduceMotion.matches) return;

  root.classList.add("lp-motion");

  /* ---------- reveal ---------- */

  const revealItems = Array.from(
    document.querySelectorAll<HTMLElement>("[data-reveal]")
  );

  revealItems.forEach((item) => {
    const delay = Number(item.dataset.revealDelay ?? 0);
    if (delay > 0) item.style.setProperty("--reveal-delay", `${delay}ms`);
  });

  if ("IntersectionObserver" in window) {
    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (!entry.isIntersecting) return;
          entry.target.classList.add("is-revealed");
          observer.unobserve(entry.target);
        });
      },
      { rootMargin: "0px 0px -9% 0px", threshold: 0.12 }
    );

    revealItems.forEach((item) => observer.observe(item));
  } else {
    revealItems.forEach((item) => item.classList.add("is-revealed"));
  }

  /* ---------- parallax ---------- */

  const parallaxItems: ParallaxItem[] = Array.from(
    document.querySelectorAll<HTMLElement>("[data-parallax]")
  ).map((element) => ({
    element,
    speed: Number(element.dataset.parallax ?? 0.05),
    rotate: Number(element.dataset.parallaxRotate ?? 0),
    max: Number(element.dataset.parallaxMax ?? 90),
    center: 0,
  }));

  const header = document.querySelector<HTMLElement>("[data-header]");
  const progress = document.querySelector<HTMLElement>("[data-progress]");
  const navLinks = Array.from(
    document.querySelectorAll<HTMLElement>("[data-nav-link]")
  );

  let frame = 0;

  const measure = () => {
    parallaxItems.forEach((item) => {
      item.element.style.setProperty("--lp-shift", "0px");
      item.element.style.setProperty("--lp-rotate", "0deg");
    });

    parallaxItems.forEach((item) => {
      const rect = item.element.getBoundingClientRect();
      item.center = rect.top + window.scrollY + rect.height / 2;
    });
  };

  const update = () => {
    frame = 0;
    if (reduceMotion.matches) return;

    const viewport = window.innerHeight;
    const scrollY = window.scrollY;

    for (const item of parallaxItems) {
      const distance = item.center - scrollY - viewport / 2;
      const shift = Math.max(
        -item.max,
        Math.min(item.max, distance * item.speed)
      );
      item.element.style.setProperty("--lp-shift", `${shift.toFixed(2)}px`);

      if (item.rotate !== 0) {
        const angle = Math.max(
          -item.rotate,
          Math.min(item.rotate, (distance / viewport) * item.rotate)
        );
        item.element.style.setProperty("--lp-rotate", `${angle.toFixed(3)}deg`);
      }
    }

    if (header) {
      header.toggleAttribute("data-scrolled", scrollY > 10);
    }

    navLinks.forEach((link) => {
      const id = link.dataset.navLink;
      const section = id ? document.getElementById(id) : null;
      if (!section) return;

      const rect = section.getBoundingClientRect();
      if (rect.top <= 140 && rect.bottom > 140) {
        link.setAttribute("aria-current", "location");
      } else {
        link.removeAttribute("aria-current");
      }
    });

    if (progress) {
      const scrollable = document.documentElement.scrollHeight - viewport;
      const ratio = scrollable > 0 ? scrollY / scrollable : 0;
      progress.style.setProperty(
        "--lp-progress",
        `${Math.min(1, Math.max(0, ratio)).toFixed(4)}`
      );
    }
  };

  const requestUpdate = () => {
    if (frame !== 0) return;
    frame = window.requestAnimationFrame(update);
  };

  const remeasure = () => {
    measure();
    update();
  };

  remeasure();
  window.addEventListener("scroll", requestUpdate, { passive: true });
  window.addEventListener("resize", remeasure, { passive: true });
  window.addEventListener("load", remeasure, { once: true });
  document.fonts?.ready.then(remeasure);

  /* ---------- pointer tilt ---------- */

  const tilt = document.querySelector<HTMLElement>("[data-tilt]");

  if (tilt && window.matchMedia("(pointer: fine)").matches) {
    let tiltFrame = 0;
    const current = { x: 0, y: 0 };
    const target = { x: 0, y: 0 };

    const applyTilt = () => {
      tiltFrame = 0;
      current.x += (target.x - current.x) * 0.16;
      current.y += (target.y - current.y) * 0.16;
      tilt.style.setProperty("--tilt-x", `${current.x.toFixed(3)}deg`);
      tilt.style.setProperty("--tilt-y", `${current.y.toFixed(3)}deg`);

      if (
        Math.abs(current.x - target.x) > 0.01 ||
        Math.abs(current.y - target.y) > 0.01
      ) {
        tiltFrame = window.requestAnimationFrame(applyTilt);
      }
    };

    const queueTilt = () => {
      if (tiltFrame !== 0) return;
      tiltFrame = window.requestAnimationFrame(applyTilt);
    };

    tilt.addEventListener("pointermove", (event) => {
      if (reduceMotion.matches) return;

      const rect = tilt.getBoundingClientRect();
      const px = (event.clientX - rect.left) / rect.width - 0.5;
      const py = (event.clientY - rect.top) / rect.height - 0.5;
      target.x = -py * 2.4;
      target.y = px * 3;
      queueTilt();
    });

    tilt.addEventListener("pointerleave", () => {
      target.x = 0;
      target.y = 0;
      queueTilt();
    });
  }

  reduceMotion.addEventListener?.("change", (event) => {
    if (!event.matches) return;
    root.classList.remove("lp-motion");
    revealItems.forEach((item) => item.classList.add("is-revealed"));
    parallaxItems.forEach((item) => {
      item.element.style.removeProperty("--lp-shift");
      item.element.style.removeProperty("--lp-rotate");
    });
    if (tilt) {
      tilt.style.removeProperty("--tilt-x");
      tilt.style.removeProperty("--tilt-y");
    }
  });
};

setup();
