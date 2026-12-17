import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';

const section = (label, directory) => ({ label, items: [{ autogenerate: { directory } }] });

export default defineConfig({
  site: 'https://worive.github.io',
  base: '/Forma',
  publicDir: './branding',
  integrations: [
    starlight({
      title: 'Forma · Development',
      logo: { src: './branding/revolve-badge.svg', replacesTitle: false },
      favicon: '/revolve-badge.svg',
      social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/Worive/Forma' }],
      customCss: ['./src/styles/forma.css'],
      sidebar: [
        { label: 'Overview', slug: '' },
        section('Getting started', 'start'),
        section('Building guides', 'guides'),
        section('Core concepts', 'concepts'),
        { label: 'All 23 tools', slug: 'tools' },
        ...['Selection', 'Build & Transform', 'Brush & Terrain', 'Utilities & World'].map(
          (label, index) => ({ ...section(label, 'tools/' + ['selection', 'build', 'terrain', 'world'][index]), collapsed: true })
        ),
        section('Schematics', 'schematics'),
        section('Advanced', 'advanced'),
        section('Help', 'help'),
      ],
    }),
  ],
});
