import { useState } from 'react';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { ProjectsPage } from './ProjectsPage';
import { FocusPage } from '../../focus/pages/FocusPage';

type ProjectsFocusTab = 'projects' | 'focus';

interface ProjectsFocusPageProps {
  initialTab?: ProjectsFocusTab;
}

export function ProjectsFocusPage({ initialTab = 'projects' }: ProjectsFocusPageProps) {
  const [tab, setTab] = useState<ProjectsFocusTab>(initialTab);

  return (
    <div className="nova-page-shell nova-pan-y">
      <NovaSegmentedControl
        aria-label="پروژه‌ها و تمرکز"
        value={tab}
        onValueChange={(v) => setTab(v as ProjectsFocusTab)}
        items={[
          { value: 'projects', label: 'پروژه‌ها' },
          { value: 'focus', label: 'تمرکز' },
        ]}
      />
      {tab === 'projects' ? <ProjectsPage /> : <FocusPage />}
    </div>
  );
}
